package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.dto.SimulateDeliveryRequest;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.service.BallService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class MatchWebSocketIntegrationTest {

    @LocalServerPort private int port;

    @Autowired private MatchRepository matchRepository;
    @Autowired private BallRepository ballRepository;
    @Autowired private BallService ballService;
    @Autowired private SubscriptionRegistry subscriptionRegistry;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String testMatchId;
    private final StandardWebSocketClient wsClient = new StandardWebSocketClient();

    @BeforeEach
    void setUp() {
        testMatchId = "ws-test-" + UUID.randomUUID().toString().substring(0, 8);
        Match match = new Match();
        match.setId(testMatchId);
        match.setTitle("WS Test Match");
        match.setTeamA("India");
        match.setTeamB("Australia");
        match.setStatus(MatchStatus.LIVE);
        match.setTotalOversLimit(20);
        match.setCurrentCycle(1);
        match.setCurrentInnings(1);
        match.setLastSeq(0L);
        matchRepository.saveAndFlush(match);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM balls WHERE match_id = ?", testMatchId);
        jdbcTemplate.update("DELETE FROM matches WHERE id = ?", testMatchId);
    }

    @Test
    void streamsLiveBallsReplaysMissedBallsInOrderAndResumesLiveWithoutDuplicates() throws Exception {
        // Connect client #1 at since=0
        BlockingQueue<JsonNode> queue1 = new LinkedBlockingQueue<>();
        WebSocketSession session1 = connect(wsUri(testMatchId, "0"), queue1);

        JsonNode sync1 = queue1.poll(5, TimeUnit.SECONDS);
        assertThat(sync1).isNotNull();
        assertThat(sync1.get("type").asText()).isEqualTo("sync_complete");
        assertThat(sync1.get("lastSeq").asLong()).isZero();

        // Commit ball #1 -> verify live delivery & complete envelope
        ballService.simulateManualDelivery(testMatchId,
                new SimulateDeliveryRequest(4, 0, ExtraType.NONE, false, null, "Rohit Sharma", "Mitchell Starc"));

        JsonNode live1 = queue1.poll(5, TimeUnit.SECONDS);
        assertThat(live1).isNotNull();
        assertThat(live1.get("type").asText()).isEqualTo("ball");
        assertThat(live1.get("seq").asLong()).isEqualTo(1L);
        assertThat(live1.get("matchId").asText()).isEqualTo(testMatchId);
        assertThat(live1.get("ball").get("runsOffBat").asInt()).isEqualTo(4);
        assertThat(live1.get("scoreboard").get("totalRuns").asInt()).isEqualTo(4);

        // Disconnect client #1
        session1.close();
        waitForActiveSessions(testMatchId, 0);

        // Commit 3 balls while disconnected (seq 2, 3, 4)
        ballService.simulateManualDelivery(testMatchId,
                new SimulateDeliveryRequest(1, 0, ExtraType.NONE, false, null, "Rohit Sharma", "Mitchell Starc"));
        ballService.simulateManualDelivery(testMatchId,
                new SimulateDeliveryRequest(6, 0, ExtraType.NONE, false, null, "Rohit Sharma", "Mitchell Starc"));
        ballService.simulateManualDelivery(testMatchId,
                new SimulateDeliveryRequest(0, 1, ExtraType.WIDE, false, null, "Rohit Sharma", "Mitchell Starc"));

        // Reconnect with since=1
        BlockingQueue<JsonNode> queue2 = new LinkedBlockingQueue<>();
        WebSocketSession session2 = connect(wsUri(testMatchId, "1"), queue2);

        List<Long> replayedSeqs = new ArrayList<>();
        JsonNode msg;
        while ((msg = queue2.poll(5, TimeUnit.SECONDS)) != null) {
            if ("sync_complete".equals(msg.get("type").asText())) {
                assertThat(msg.get("lastSeq").asLong()).isEqualTo(4L);
                break;
            }
            assertThat(msg.get("type").asText()).isEqualTo("ball");
            replayedSeqs.add(msg.get("seq").asLong());
        }
        assertThat(replayedSeqs).containsExactly(2L, 3L, 4L);

        // Commit live ball #5 and verify immediate continuation without duplicates
        ballService.simulateManualDelivery(testMatchId,
                new SimulateDeliveryRequest(2, 0, ExtraType.NONE, false, null, "Rohit Sharma", "Mitchell Starc"));
        JsonNode live5 = queue2.poll(5, TimeUnit.SECONDS);
        assertThat(live5).isNotNull();
        assertThat(live5.get("type").asText()).isEqualTo("ball");
        assertThat(live5.get("seq").asLong()).isEqualTo(5L);

        session2.close();
        waitForActiveSessions(testMatchId, 0);
    }

    @Test
    void rejectsUnknownMatchAndInvalidSince() {
        assertThatThrownBy(() -> connect(wsUri("does-not-exist", "0"), new LinkedBlockingQueue<>()))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connect(wsUri(testMatchId, "-5"), new LinkedBlockingQueue<>()))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connect(wsUri(testMatchId, "abc"), new LinkedBlockingQueue<>()))
                .isInstanceOf(Exception.class);
    }

    private URI wsUri(String matchId, String since) {
        return URI.create("ws://localhost:" + port + "/ws?matchId=" + matchId + "&since=" + since);
    }

    private WebSocketSession connect(URI uri, BlockingQueue<JsonNode> queue) throws Exception {
        return wsClient.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
                queue.add(objectMapper.readTree(message.getPayload()));
            }
        }, uri.toString()).get(5, TimeUnit.SECONDS);
    }

    private void waitForActiveSessions(String matchId, int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            if (subscriptionRegistry.getActiveSessionCount(matchId) == expected) {
                return;
            }
            Thread.sleep(25);
        }
        assertThat(subscriptionRegistry.getActiveSessionCount(matchId)).isEqualTo(expected);
    }
}
