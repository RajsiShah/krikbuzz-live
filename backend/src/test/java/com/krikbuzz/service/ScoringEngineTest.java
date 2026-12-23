package com.krikbuzz.service;

import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ScoringEngineTest {

    @Test
    void emptyInningsHasZeroScoreAndZeroRunRate() {
        Match match = demoMatch();
        ScoreboardDto board = ScoringEngine.calculateScoreboard(match, List.of());

        assertThat(board.totalRuns()).isZero();
        assertThat(board.wickets()).isZero();
        assertThat(board.extras()).isZero();
        assertThat(board.legalBalls()).isZero();
        assertThat(board.overs()).isEqualTo("0.0");
        assertThat(board.runRate()).isZero();
        assertThat(board.currentOver()).isEqualTo(1);
    }

    @Test
    void formatsOversInBaseSixNotDecimal() {
        assertThat(ScoringEngine.formatOvers(0)).isEqualTo("0.0");
        assertThat(ScoringEngine.formatOvers(5)).isEqualTo("0.5");
        assertThat(ScoringEngine.formatOvers(6)).isEqualTo("1.0");
        assertThat(ScoringEngine.formatOvers(92)).isEqualTo("15.2");
        assertThat(ScoringEngine.formatOvers(95)).isEqualTo("15.5");
        assertThat(ScoringEngine.formatOvers(96)).isEqualTo("16.0");
    }

    @Test
    void wideAndNoBallAddExtrasWithoutIncrementingLegalBalls() {
        Match match = demoMatch();
        List<Ball> balls = List.of(
                ball(match, 1, 4, 0, ExtraType.NONE, false, true),
                ball(match, 2, 0, 1, ExtraType.WIDE, false, false),
                ball(match, 3, 2, 1, ExtraType.NO_BALL, false, false),
                ball(match, 4, 0, 2, ExtraType.BYE, false, true),
                ball(match, 5, 0, 0, ExtraType.NONE, true, true)
        );

        ScoreboardDto board = ScoringEngine.calculateScoreboard(match, balls);

        assertThat(board.totalRuns()).isEqualTo(10); // 4 + 1 + 3 + 2 + 0
        assertThat(board.extras()).isEqualTo(4);     // 1 (WD) + 1 (NB) + 2 (BYE)
        assertThat(board.wickets()).isEqualTo(1);
        assertThat(board.legalBalls()).isEqualTo(3);
        assertThat(board.overs()).isEqualTo("0.3");
        assertThat(board.runRate()).isEqualTo(20.0);
    }

    @Test
    void wideOnSixthBallDoesNotCompleteOver() {
        Match match = demoMatch();
        List<Ball> balls = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            balls.add(ball(match, i, 1, 0, ExtraType.NONE, false, true));
        }
        balls.add(ball(match, 6, 0, 1, ExtraType.WIDE, false, false));

        ScoreboardDto board = ScoringEngine.calculateScoreboard(match, balls);
        assertThat(board.totalRuns()).isEqualTo(6);
        assertThat(board.legalBalls()).isEqualTo(5);
        assertThat(board.overs()).isEqualTo("0.5");
        assertThat(board.currentOver()).isEqualTo(1);

        balls.add(ball(match, 7, 6, 0, ExtraType.NONE, false, true));
        ScoreboardDto afterLegalSixth = ScoringEngine.calculateScoreboard(match, balls);
        assertThat(afterLegalSixth.totalRuns()).isEqualTo(12);
        assertThat(afterLegalSixth.legalBalls()).isEqualTo(6);
        assertThat(afterLegalSixth.overs()).isEqualTo("1.0");
        assertThat(afterLegalSixth.currentOver()).isEqualTo(2);
    }

    @Test
    void detectsInningsCompletionRules() {
        assertThat(ScoringEngine.isInningsComplete(1, 100, 10, 60, 20, null)).isTrue();
        assertThat(ScoringEngine.isInningsComplete(1, 180, 4, 120, 20, null)).isTrue();
        assertThat(ScoringEngine.isInningsComplete(1, 180, 4, 119, 20, null)).isFalse();
        assertThat(ScoringEngine.isInningsComplete(2, 151, 3, 90, 20, 151)).isTrue();
        assertThat(ScoringEngine.isInningsComplete(2, 150, 3, 90, 20, 151)).isFalse();
    }

    private Match demoMatch() {
        Match m = new Match();
        m.setId("demo");
        m.setStatus(MatchStatus.LIVE);
        m.setTotalOversLimit(20);
        m.setCurrentInnings(1);
        return m;
    }

    private Ball ball(Match match, long seq, int bat, int extra, ExtraType extraType, boolean wicket, boolean legal) {
        Ball b = new Ball();
        b.setId(UUID.randomUUID());
        b.setMatch(match);
        b.setSeq(seq);
        b.setInnings(1);
        b.setOverNumber(1);
        b.setBallInOver(1);
        b.setBatsman("Virat Kohli");
        b.setBowler("Mitchell Starc");
        b.setRunsOffBat(bat);
        b.setExtraRuns(extra);
        b.setExtraType(extraType);
        b.setWicket(wicket);
        b.setLegal(legal);
        return b;
    }
}
