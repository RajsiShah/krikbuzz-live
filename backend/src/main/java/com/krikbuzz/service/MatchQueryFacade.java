package com.krikbuzz.service;

import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.exception.ResourceNotFoundException;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Authoritative read-only cricket statistics facade strictly isolated by (matchId, cycle, innings).
 * Reuses ScoringEngine for scoreboard metrics and enforces official cricket stats rules:
 * - Batter runs: runs_off_bat only.
 * - Batter balls faced: excludes WIDE; includes NONE, NO_BALL, BYE, LEG_BYE.
 * - Bowler runs conceded: runs_off_bat + WIDE/NO_BALL extras (BYE/LEG_BYE NOT charged).
 * - Bowler wickets: excludes RUN_OUT and other non-bowler dismissals.
 */
@Service
public class MatchQueryFacade {

    /**
     * Supported CricketRoster wicket types: CAUGHT, BOWLED, LBW, RUN_OUT, STUMPED.
     * Non-bowler dismissals excluded defensively.
     */
    private static final Set<String> NON_BOWLER_DISMISSALS = Set.of(
            "RUN_OUT", "RETIRED_OUT", "OBSTRUCTING_FIELD", "TIMED_OUT", "HIT_BALL_TWICE"
    );

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;

    public MatchQueryFacade(MatchRepository matchRepository, BallRepository ballRepository) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
    }

    public record BatterStat(String name, int runs, int ballsFaced, int fours, int sixes, boolean isOut) {
    }

    public record BowlerStat(String name, int wickets, int runsConceded, int legalBalls) {
    }

    public record ExtrasBreakdown(int total, int wides, int noBalls, int byes, int legByes) {
    }

    public record InningsSnapshot(
            String matchId,
            String teamA,
            String teamB,
            String status,
            int cycleNumber,
            int innings,
            Integer targetRuns,
            ScoreboardDto scoreboard,
            List<Ball> balls,
            Map<String, BatterStat> batters,
            Map<String, BowlerStat> bowlers,
            ExtrasBreakdown extras
    ) {
        public boolean isEmpty() {
            return balls.isEmpty();
        }
    }

    @Transactional(readOnly = true)
    public InningsSnapshot loadInningsSnapshot(String matchId, Integer requestedInnings) {
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));

        int cycle = match.getCurrentCycle();
        int targetInnings = (requestedInnings != null) ? requestedInnings : match.getCurrentInnings();
        return loadInningsSnapshot(match, cycle, targetInnings);
    }

    @Transactional(readOnly = true)
    public InningsSnapshot loadInningsSnapshot(String matchId, int cycleNumber, int innings) {
        Match match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found: " + matchId));
        return loadInningsSnapshot(match, cycleNumber, innings);
    }

    private InningsSnapshot loadInningsSnapshot(Match match, int cycle, int targetInnings) {
        List<Ball> balls = ballRepository
                .findByMatchIdAndCycleNumberAndInningsOrderBySeqAsc(match.getId(), cycle, targetInnings);

        ScoreboardDto baseBoard = ScoringEngine.calculateScoreboard(match, balls);
        ScoreboardDto scopedBoard = new ScoreboardDto(
                targetInnings,
                baseBoard.totalRuns(),
                baseBoard.wickets(),
                baseBoard.extras(),
                baseBoard.legalBalls(),
                baseBoard.overs(),
                baseBoard.runRate(),
                baseBoard.currentOver(),
                match.getTargetRuns(),
                match.getStatus().name(),
                baseBoard.recentBalls()
        );

        return new InningsSnapshot(
                match.getId(),
                match.getTeamA(),
                match.getTeamB(),
                match.getStatus().name(),
                cycle,
                targetInnings,
                match.getTargetRuns(),
                scopedBoard,
                balls,
                computeBatters(balls),
                computeBowlers(balls),
                computeExtras(balls)
        );
    }

    public static boolean isBowlerWicket(Ball ball) {
        if (!ball.isWicket()) {
            return false;
        }
        String type = ball.getWicketType() != null ? ball.getWicketType().trim().toUpperCase(Locale.ROOT) : "";
        return !NON_BOWLER_DISMISSALS.contains(type);
    }

    public static List<BatterStat> findTopScorers(Map<String, BatterStat> batters) {
        if (batters.isEmpty()) {
            return List.of();
        }
        int maxRuns = batters.values().stream()
                .mapToInt(BatterStat::runs)
                .max()
                .orElse(0);
        return batters.values().stream()
                .filter(b -> b.runs() == maxRuns)
                .sorted(Comparator.comparing(BatterStat::name))
                .toList();
    }

    private Map<String, BatterStat> computeBatters(List<Ball> balls) {
        Map<String, int[]> stats = new LinkedHashMap<>(); // [runs, ballsFaced, fours, sixes, isOut]
        for (Ball ball : balls) {
            int[] s = stats.computeIfAbsent(ball.getBatsman(), ignored -> new int[5]);
            s[0] += ball.getRunsOffBat();
            // Wides do NOT count as balls faced; NO_BALL, BYE, LEG_BYE, and NONE DO count.
            if (ball.getExtraType() != ExtraType.WIDE) {
                s[1]++;
            }
            if (ball.getRunsOffBat() == 4) {
                s[2]++;
            } else if (ball.getRunsOffBat() == 6) {
                s[3]++;
            }
            if (ball.isWicket()) {
                s[4] = 1;
            }
        }
        Map<String, BatterStat> result = new LinkedHashMap<>();
        stats.forEach((name, s) -> result.put(name, new BatterStat(name, s[0], s[1], s[2], s[3], s[4] == 1)));
        return result;
    }

    private Map<String, BowlerStat> computeBowlers(List<Ball> balls) {
        Map<String, int[]> stats = new LinkedHashMap<>(); // [wickets, runsConceded, legalBalls]
        for (Ball ball : balls) {
            int[] s = stats.computeIfAbsent(ball.getBowler(), ignored -> new int[3]);
            if (isBowlerWicket(ball)) {
                s[0]++;
            }
            // BYE and LEG_BYE are NOT charged to the bowler.
            int bowlerRuns = ball.getRunsOffBat();
            if (ball.getExtraType() == ExtraType.WIDE || ball.getExtraType() == ExtraType.NO_BALL) {
                bowlerRuns += ball.getExtraRuns();
            }
            s[1] += bowlerRuns;
            if (ball.isLegal()) {
                s[2]++;
            }
        }
        Map<String, BowlerStat> result = new LinkedHashMap<>();
        stats.forEach((name, s) -> result.put(name, new BowlerStat(name, s[0], s[1], s[2])));
        return result;
    }

    private ExtrasBreakdown computeExtras(List<Ball> balls) {
        int wides = 0;
        int noBalls = 0;
        int byes = 0;
        int legByes = 0;
        for (Ball ball : balls) {
            switch (ball.getExtraType()) {
                case WIDE -> wides += ball.getExtraRuns();
                case NO_BALL -> noBalls += ball.getExtraRuns();
                case BYE -> byes += ball.getExtraRuns();
                case LEG_BYE -> legByes += ball.getExtraRuns();
                case NONE -> {
                }
            }
        }
        return new ExtrasBreakdown(wides + noBalls + byes + legByes, wides, noBalls, byes, legByes);
    }

    public static List<Ball> lastDeliveries(List<Ball> balls, int count) {
        int start = Math.max(0, balls.size() - count);
        return new ArrayList<>(balls.subList(start, balls.size()));
    }
}
