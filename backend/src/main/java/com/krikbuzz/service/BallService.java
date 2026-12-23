package com.krikbuzz.service;

import com.krikbuzz.dto.BallCommittedEvent;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.dto.SimulateDeliveryRequest;
import com.krikbuzz.dto.SimulateDeliveryResponse;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import jakarta.persistence.EntityManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

@Service
public class BallService {

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final EntityManager entityManager;
    private final Random random = new Random();

    public BallService(
            MatchRepository matchRepository,
            BallRepository ballRepository,
            ApplicationEventPublisher eventPublisher,
            EntityManager entityManager
    ) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
        this.eventPublisher = eventPublisher;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<BallDto> getBallsSince(String matchId, long sinceSeq) {
        if (!matchRepository.existsById(matchId)) {
            throw new ResourceNotFoundException("Match not found: " + matchId);
        }
        return ballRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, sinceSeq).stream()
                .map(BallDto::from)
                .toList();
    }

    /**
     * Scheduled simulator entry point: uses a non-blocking PostgreSQL transaction advisory lock
     * so duplicate simulator instances never generate conflicting deliveries.
     */
    @Transactional
    public Optional<SimulateDeliveryResponse> simulateTickIfLeader(String matchId) {
        Boolean acquired = (Boolean) entityManager
                .createNativeQuery("SELECT pg_try_advisory_xact_lock(hashtext('krikbuzz_sim_' || :matchId))")
                .setParameter("matchId", matchId)
                .getSingleResult();
        if (!Boolean.TRUE.equals(acquired)) {
            return Optional.empty();
        }
        return Optional.of(ingestNextDeliveryLocked(matchId, null));
    }

    /**
     * Admin on-demand simulation entry point: acquires the same advisory + row lock so it
     * never races against the continuous demo simulator.
     */
    @Transactional
    public SimulateDeliveryResponse simulateManualDelivery(String matchId, SimulateDeliveryRequest request) {
        entityManager
                .createNativeQuery("SELECT pg_advisory_xact_lock(hashtext('krikbuzz_sim_' || :matchId))")
                .setParameter("matchId", matchId)
                .getSingleResult();
        return ingestNextDeliveryLocked(matchId, request);
    }

    private SimulateDeliveryResponse ingestNextDeliveryLocked(String matchId, SimulateDeliveryRequest override) {
        Match match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

        // Transition match lifecycle cleanly when looping the demo match (seq NEVER resets).
        if (match.getStatus() == MatchStatus.INNINGS_BREAK) {
            match.setCurrentInnings(2);
            match.setStatus(MatchStatus.LIVE);
        } else if (match.getStatus() == MatchStatus.COMPLETED) {
            match.setCurrentCycle(match.getCurrentCycle() + 1);
            match.setCurrentInnings(1);
            match.setTargetRuns(null);
            match.setStatus(MatchStatus.LIVE);
        }

        int cycle = match.getCurrentCycle();
        int innings = match.getCurrentInnings();
        List<Ball> existingBalls = ballRepository
                .findByMatchIdAndCycleNumberAndInningsOrderBySeqAsc(matchId, cycle, innings);

        ScoreboardDto priorBoard = ScoringEngine.calculateScoreboard(match, existingBalls);
        int priorLegalBalls = priorBoard.legalBalls();
        int overNumber = (priorLegalBalls / 6) + 1;
        int ballInOver = (priorLegalBalls % 6) + 1;

        Ball ball = buildNextBall(match, cycle, innings, overNumber, ballInOver, priorBoard.wickets(), override);
        long nextSeq = match.getLastSeq() + 1;
        ball.setSeq(nextSeq);

        ball = ballRepository.saveAndFlush(ball);
        match.setLastSeq(nextSeq);

        List<Ball> updatedBalls = new ArrayList<>(existingBalls);
        updatedBalls.add(ball);
        ScoreboardDto updatedBoard = ScoringEngine.calculateScoreboard(match, updatedBalls);

        boolean overCompleted = ball.isLegal() && (updatedBoard.legalBalls() % 6 == 0);
        boolean inningsDone = ScoringEngine.isInningsComplete(
                innings,
                updatedBoard.totalRuns(),
                updatedBoard.wickets(),
                updatedBoard.legalBalls(),
                match.getTotalOversLimit(),
                match.getTargetRuns()
        );

        boolean inningsCompleted = false;
        boolean matchCompleted = false;
        if (inningsDone) {
            if (innings == 1) {
                match.setTargetRuns(updatedBoard.totalRuns() + 1);
                match.setStatus(MatchStatus.INNINGS_BREAK);
                inningsCompleted = true;
            } else {
                match.setStatus(MatchStatus.COMPLETED);
                inningsCompleted = true;
                matchCompleted = true;
            }
        }

        matchRepository.save(match);

        ScoreboardDto finalBoard = new ScoreboardDto(
                updatedBoard.innings(),
                updatedBoard.totalRuns(),
                updatedBoard.wickets(),
                updatedBoard.extras(),
                updatedBoard.legalBalls(),
                updatedBoard.overs(),
                updatedBoard.runRate(),
                updatedBoard.currentOver(),
                match.getTargetRuns(),
                match.getStatus().name(),
                updatedBoard.recentBalls()
        );

        BallDto ballDto = BallDto.from(ball);
        eventPublisher.publishEvent(new BallCommittedEvent(
                matchId,
                cycle,
                nextSeq,
                innings,
                overNumber,
                overCompleted,
                inningsCompleted,
                matchCompleted,
                ballDto,
                finalBoard
        ));

        return new SimulateDeliveryResponse("ball", nextSeq, matchId, ballDto, finalBoard);
    }

    private Ball buildNextBall(
            Match match,
            int cycle,
            int innings,
            int overNumber,
            int ballInOver,
            int priorWickets,
            SimulateDeliveryRequest override
    ) {
        Ball ball = new Ball();
        ball.setMatch(match);
        ball.setCycleNumber(cycle);
        ball.setInnings(innings);
        ball.setOverNumber(overNumber);
        ball.setBallInOver(ballInOver);

        String defaultBatsman = CricketRoster.batterFor(innings, priorWickets);
        String defaultBowler = CricketRoster.bowlerFor(innings, overNumber);

        if (override != null && hasAnyDeliveryField(override)) {
            ExtraType extraType = override.extraType() != null ? override.extraType() : ExtraType.NONE;
            int requestedBat = override.runsOffBat() != null ? override.runsOffBat() : 0;
            int requestedExtra = override.extraRuns() != null ? override.extraRuns() : 0;
            boolean wicket = Boolean.TRUE.equals(override.isWicket());

            applyNormalizedDelivery(ball, extraType, requestedBat, requestedExtra, wicket, override.wicketType());
            ball.setBatsman(notBlankOrDefault(override.batsman(), defaultBatsman));
            ball.setBowler(notBlankOrDefault(override.bowler(), defaultBowler));
            return ball;
        }

        // Realistic weighted outcome distribution
        int roll = random.nextInt(100);
        ball.setBatsman(notBlankOrDefault(override != null ? override.batsman() : null, defaultBatsman));
        ball.setBowler(notBlankOrDefault(override != null ? override.bowler() : null, defaultBowler));

        if (roll < 30) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 0, 0, false, null);
        } else if (roll < 58) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 1, 0, false, null);
        } else if (roll < 68) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 2, 0, false, null);
        } else if (roll < 70) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 3, 0, false, null);
        } else if (roll < 82) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 4, 0, false, null);
        } else if (roll < 88) {
            applyNormalizedDelivery(ball, ExtraType.NONE, 6, 0, false, null);
        } else if (roll < 93) {
            String wType = CricketRoster.WICKET_TYPES.get(random.nextInt(CricketRoster.WICKET_TYPES.size()));
            applyNormalizedDelivery(ball, ExtraType.NONE, 0, 0, true, wType);
        } else if (roll < 97) {
            applyNormalizedDelivery(ball, ExtraType.WIDE, 0, 1, false, null);
        } else {
            applyNormalizedDelivery(ball, ExtraType.NO_BALL, 0, 1, false, null);
        }
        return ball;
    }

    private void applyNormalizedDelivery(
            Ball ball,
            ExtraType extraType,
            int requestedBat,
            int requestedExtra,
            boolean wicket,
            String wicketType
    ) {
        boolean legal = ScoringEngine.isLegalDelivery(extraType);
        ball.setExtraType(extraType);
        ball.setLegal(legal);

        switch (extraType) {
            case WIDE -> {
                ball.setRunsOffBat(0);
                ball.setExtraRuns(Math.max(1, requestedExtra));
            }
            case NO_BALL -> {
                ball.setRunsOffBat(requestedBat);
                ball.setExtraRuns(Math.max(1, requestedExtra));
            }
            case BYE, LEG_BYE -> {
                ball.setRunsOffBat(0);
                ball.setExtraRuns(Math.max(1, requestedExtra));
            }
            case NONE -> {
                ball.setRunsOffBat(requestedBat);
                ball.setExtraRuns(0);
            }
        }

        ball.setWicket(wicket && extraType != ExtraType.WIDE && extraType != ExtraType.NO_BALL);
        ball.setWicketType(ball.isWicket()
                ? (wicketType != null && !wicketType.isBlank() ? wicketType.trim().toUpperCase() : "CAUGHT")
                : null);
    }

    private boolean hasAnyDeliveryField(SimulateDeliveryRequest req) {
        return req.runsOffBat() != null || req.extraRuns() != null || req.extraType() != null || req.isWicket() != null;
    }

    private String notBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }
}
