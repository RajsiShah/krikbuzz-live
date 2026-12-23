package com.krikbuzz.websocket;

import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.Match;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.service.ScoringEngine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads missed deliveries from PostgreSQL in ascending sequence order and attaches
 * authoritative scoreboard snapshots computed via ScoringEngine.
 */
@Service
public class BallReplayService {

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;

    public BallReplayService(MatchRepository matchRepository, BallRepository ballRepository) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
    }

    @Transactional(readOnly = true)
    public List<WsEvent> getMissedBallEvents(String matchId, long sinceSeq) {
        Match match = matchRepository.findById(matchId).orElse(null);
        if (match == null) {
            return List.of();
        }

        List<Ball> missed = ballRepository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, sinceSeq);
        if (missed.isEmpty()) {
            return List.of();
        }

        Map<String, List<Ball>> inningsContext = new HashMap<>();
        List<WsEvent> events = new ArrayList<>(missed.size());

        for (Ball ball : missed) {
            String key = ball.getCycleNumber() + ":" + ball.getInnings();
            List<Ball> cumulative = inningsContext.computeIfAbsent(key, ignored -> {
                List<Ball> allInningsBalls = ballRepository
                        .findByMatchIdAndCycleNumberAndInningsOrderBySeqAsc(
                                matchId, ball.getCycleNumber(), ball.getInnings());
                List<Ball> prior = new ArrayList<>();
                for (Ball b : allInningsBalls) {
                    if (b.getSeq() < ball.getSeq()) {
                        prior.add(b);
                    }
                }
                return prior;
            });

            cumulative.add(ball);
            ScoreboardDto board = ScoringEngine.calculateScoreboard(match, cumulative);
            ScoreboardDto ballBoard = new ScoreboardDto(
                    ball.getInnings(),
                    board.totalRuns(),
                    board.wickets(),
                    board.extras(),
                    board.legalBalls(),
                    board.overs(),
                    board.runRate(),
                    board.currentOver(),
                    board.targetRuns(),
                    board.status(),
                    board.recentBalls()
            );
            events.add(WsEvent.ball(matchId, ball.getSeq(), BallDto.from(ball), ballBoard));
        }

        return events;
    }
}
