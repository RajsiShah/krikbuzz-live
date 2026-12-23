package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.krikbuzz.dto.ChatMessageDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class RedisMatchEventPublisherTest {

    private StringRedisTemplate redisTemplate;
    private ObjectMapper objectMapper;
    private RedisMatchEventPublisher publisher;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        publisher = new RedisMatchEventPublisher(redisTemplate, objectMapper);
    }

    @Test
    void publishesSerializedEventToMatchChannel() throws Exception {
        ChatMessageDto msg = new ChatMessageDto(
                UUID.randomUUID(), "demo", UUID.randomUUID(), "Virat", "What a shot!", Instant.parse("2026-12-22T10:00:00Z")
        );
        WsEvent event = WsEvent.chat("demo", msg);

        publisher.publish(event);

        ArgumentCaptor<String> channelCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).convertAndSend(channelCaptor.capture(), payloadCaptor.capture());

        assertThat(channelCaptor.getValue()).isEqualTo("krikbuzz:match:demo");
        WsEvent decoded = objectMapper.readValue(payloadCaptor.getValue(), WsEvent.class);
        assertThat(decoded.type()).isEqualTo("chat");
        assertThat(decoded.matchId()).isEqualTo("demo");
        assertThat(decoded.seq()).isNull();
        assertThat(decoded.message().text()).isEqualTo("What a shot!");
    }

    @Test
    void swallowsRedisPublishFailureSafely() {
        doThrow(new RuntimeException("Redis connection refused"))
                .when(redisTemplate).convertAndSend(anyString(), anyString());

        WsEvent event = WsEvent.leaderboardUpdated("demo", 1, 5);
        assertThatCode(() -> publisher.publish(event)).doesNotThrowAnyException();
    }

    @Test
    void ignoresNullOrBlankMatchIdEvents() {
        publisher.publish(null);
        publisher.publish(WsEvent.leaderboardUpdated("   ", 1, 2));
        verifyNoInteractions(redisTemplate);
    }
}
