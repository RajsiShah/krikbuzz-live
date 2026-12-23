package com.krikbuzz.service;

import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.dto.BallDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.Commentary;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.CommentaryRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.websocket.MatchEventPublisher;
import com.krikbuzz.websocket.WsEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {
        "app.simulator.enabled=false",
        "app.commentary.enabled=true",
        "app.commentary.cutoff-timestamp=2026-12-22T00:00:00Z",
        "app.commentary.recovery-interval-ms=600000"
})
class CommentaryIntegrationTest {

    @Autowired private MatchRepository matchRepository;
    @Autowired private BallRepository ballRepository;
    @Autowired private CommentaryRepository commentaryRepository;
    @Autowired private CommentaryService commentaryService;
    @Autowired private CommentaryRecoveryService recoveryService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private AIRouterService aiRouterService;
    @MockitoBean private MatchEventPublisher eventPublisher;

    private String matchId;
    private Match match;

    @BeforeEach
    void setUp() {
        matchId = "comm-test-" + UUID.randomUUID().toString().substring(0, 8);
        match = new Match();
        match.setId(matchId);
        match.setTitle("Commentary Test");
        match.setTeamA("India");
        match.setTeamB("Australia");
        match.setStatus(MatchStatus.LIVE);
        match.setTotalOversLimit(20);
        match.setCurrentCycle(1);
        match.setCurrentInnings(1);
        match.setLastSeq(0L);
        match = matchRepository.saveAndFlush(match);
        reset(aiRouterService, eventPublisher);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM commentaries WHERE match_id = ?", matchId);
        jdbcTemplate.update("DELETE FROM balls WHERE match_id = ?", matchId);
        jdbcTemplate.update("DELETE FROM matches WHERE id = ?", matchId);
    }

    @Test
    void savesAiCommentaryOnceAndBroadcastsOnlyWinnerWithSeqNull() {
        Ball ball = persistBall(1L, Instant.parse("2026-12-22T06:00:00Z"), 6);
        BallDto dto = BallDto.from(ball);

        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GEMINI", " \"Virat launches a towering six!\" ", 25L));

        assertThat(commentaryService.generateAndSave(dto)).isTrue();
        // Second call must be a no-op (no duplicate insert, no duplicate WS broadcast)
        assertThat(commentaryService.generateAndSave(dto)).isFalse();

        Commentary saved = commentaryRepository.findByBallId(ball.getId()).orElseThrow();
        assertThat(saved.getProvider()).isEqualTo("GEMINI");
        assertThat(saved.getText()).isEqualTo("Virat launches a towering six!");

        verify(eventPublisher, times(1)).publish(argThat((WsEvent ev) ->
                "commentary".equals(ev.type())
                        && ev.seq() == null
                        && ball.getId().equals(ev.ballId())
                        && Long.valueOf(1L).equals(ev.ballSeq())
        ));
    }

    @Test
    void fallsBackDeterministicallyWhenAiUnavailable() {
        Ball ball = persistBall(2L, Instant.parse("2026-12-22T06:00:05Z"), 4);
        when(aiRouterService.generate(any(), any()))
                .thenThrow(new AIProviderUnavailableException("down"));

        assertThat(commentaryService.generateAndSave(BallDto.from(ball))).isTrue();
        Commentary saved = commentaryRepository.findByBallId(ball.getId()).orElseThrow();
        assertThat(saved.getProvider()).isEqualTo("FALLBACK");
        assertThat(saved.getText()).contains("FOUR!");
    }

    @Test
    void recoverySweepRespectsCutoffAndBackfillsMissingBallsOnly() {
        Ball oldBall = persistBall(3L, Instant.parse("2026-12-21T23:00:00Z"), 1); // BEFORE cutoff
        Ball newBall = persistBall(4L, Instant.parse("2026-12-22T06:05:00Z"), 4); // AFTER cutoff

        int recovered = recoveryService.recoverMissingCommentaries();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        assertThat(commentaryRepository.existsByBallId(oldBall.getId())).isFalse();
        Commentary savedNew = commentaryRepository.findByBallId(newBall.getId()).orElseThrow();
        assertThat(savedNew.getProvider()).isEqualTo("FALLBACK");
    }

    private Ball persistBall(long seq, Instant createdAt, int runs) {
        Ball b = new Ball();
        b.setMatch(match);
        b.setCycleNumber(1);
        b.setSeq(seq);
        b.setInnings(1);
        b.setOverNumber(1);
        b.setBallInOver(1);
        b.setBatsman("Virat Kohli");
        b.setBowler("Mitchell Starc");
        b.setRunsOffBat(runs);
        b.setExtraRuns(0);
        b.setExtraType(ExtraType.NONE);
        b.setWicket(false);
        b.setLegal(true);
        b.setCreatedAt(createdAt);
        return ballRepository.saveAndFlush(b);
    }
}
