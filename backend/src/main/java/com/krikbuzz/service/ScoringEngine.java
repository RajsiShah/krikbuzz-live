package com.krikbuzz.service;

import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Single authoritative cricket scoring engine.
 * Used identically by REST APIs, simulator, and future WebSocket broadcasts.
 */
public final class ScoringEngine {

    private static final int RECENT_BALLS_LIMIT = 12;

    private ScoringEngine() {
    }

    public static boolean isLegalDelivery(ExtraType extraType) {
        return extraType != ExtraType.WIDE && extraType != ExtraType.NO_BALL;
    }

    public static int calculateBallTeamRuns(Ball ball) {
        return ball.getRunsOffBat() + ball.getExtraRuns();
    }

    public static int calculateOverRuns(List<Ball> overBalls) {
        return overBalls.stream().mapToInt(ScoringEngine::calculateBallTeamRuns).sum();
    }

    public static String formatOvers(int legalBalls) {
        int completedOvers = legalBalls / 6;
        int ballsInCurrentOver = legalBalls % 6;
        return completedOvers + "." + ballsInCurrentOver;
    }

    public static double calculateRunRate(int totalRuns, int legalBalls) {
        if (legalBalls <= 0) {
            return 0.0;
        }
        double decimalOvers = legalBalls / 6.0;
        return BigDecimal.valueOf(totalRuns / decimalOvers)
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    public static ScoreboardDto calculateScoreboard(Match match, List<Ball> inningsBalls) {
        int totalRuns = 0;
        int extras = 0;
        int wickets = 0;
        int legalBalls = 0;

        for (Ball ball : inningsBalls) {
            totalRuns += calculateBallTeamRuns(ball);
            extras += ball.getExtraRuns();
            if (ball.isWicket()) {
                wickets++;
            }
            if (ball.isLegal()) {
                legalBalls++;
            }
        }

        int currentOver = Math.min(match.getTotalOversLimit(), (legalBalls / 6) + 1);
        int startIdx = Math.max(0, inningsBalls.size() - RECENT_BALLS_LIMIT);
        List<BallDto> recentBalls = inningsBalls.subList(startIdx, inningsBalls.size()).stream()
                .map(BallDto::from)
                .toList();

        return new ScoreboardDto(
                match.getCurrentInnings(),
                totalRuns,
                wickets,
                extras,
                legalBalls,
                formatOvers(legalBalls),
                calculateRunRate(totalRuns, legalBalls),
                currentOver,
                match.getTargetRuns(),
                match.getStatus().name(),
                recentBalls
        );
    }

    public static boolean isInningsComplete(
            int innings,
            int totalRuns,
            int wickets,
            int legalBalls,
            int totalOversLimit,
            Integer targetRuns
    ) {
        if (wickets >= 10) {
            return true;
        }
        if (legalBalls >= totalOversLimit * 6) {
            return true;
        }
        return innings == 2 && targetRuns != null && totalRuns >= targetRuns;
    }
}
