package com.krikbuzz.service;

import com.krikbuzz.dto.BallDto;
import com.krikbuzz.websocket.WsEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CommentaryServiceTest {

    @Test
    void buildsDeterministicFallbackForKeyDeliveries() {
        BallDto six = ball(6, 0, "NONE", false, null);
        BallDto wicket = ball(0, 0, "NONE", true, "LBW");
        BallDto wide = ball(0, 1, "WIDE", false, null);
        BallDto dot = ball(0, 0, "NONE", false, null);

        assertThat(CommentaryService.buildDeterministicFallback(six)).contains("SIX!");
        assertThat(CommentaryService.buildDeterministicFallback(wicket)).contains("WICKET!").contains("lbw");
        assertThat(CommentaryService.buildDeterministicFallback(wide)).contains("Wide ball");
        assertThat(CommentaryService.buildDeterministicFallback(dot)).contains("Dot ball");
    }

    @Test
    void commentaryWsEventKeepsSeqNullToAvoidReplaySuppression() {
        UUID ballId = UUID.randomUUID();
        WsEvent ev = WsEvent.commentary("demo", ballId, 101L, "Massive six!");

        assertThat(ev.type()).isEqualTo("commentary");
        assertThat(ev.seq()).isNull();
        assertThat(ev.ballId()).isEqualTo(ballId);
        assertThat(ev.ballSeq()).isEqualTo(101L);
        assertThat(ev.text()).isEqualTo("Massive six!");
    }

    private BallDto ball(int bat, int extra, String extraType, boolean wicket, String wicketType) {
        return new BallDto(
                UUID.randomUUID(), "demo", 10L, 1, 2, 4,
                "Virat Kohli", "Mitchell Starc", bat, extra, extraType,
                wicket, wicketType, !extraType.equals("WIDE") && !extraType.equals("NO_BALL"),
                Instant.now()
        );
    }
}
