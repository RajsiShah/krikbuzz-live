package com.krikbuzz.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.connection.DefaultMessage;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class RedisMatchEventSubscriberTest {

    private SubscriptionRegistry registry;
    private ObjectMapper objectMapper;
    private RedisMatchEventSubscriber subscriber;

    @BeforeEach
    void setUp() {
        registry = mock(SubscriptionRegistry.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        subscriber = new RedisMatchEventSubscriber(registry, objectMapper);
    }

    @Test
    void deserializesAndForwardsCommentaryEventToLocalRegistry() throws Exception {
        UUID ballId = UUID.randomUUID();
        WsEvent event = WsEvent.commentary("demo", ballId, 42L, "Cracking cover drive!");
        byte[] body = objectMapper.writeValueAsBytes(event);
        DefaultMessage message = new DefaultMessage("krikbuzz:match:demo".getBytes(StandardCharsets.UTF_8), body);

        subscriber.onMessage(message, "krikbuzz:match:*".getBytes(StandardCharsets.UTF_8));

        ArgumentCaptor<WsEvent> captor = ArgumentCaptor.forClass(WsEvent.class);
        verify(registry).publish(captor.capture());
        WsEvent forwarded = captor.getValue();
        assertThat(forwarded.type()).isEqualTo("commentary");
        assertThat(forwarded.matchId()).isEqualTo("demo");
        assertThat(forwarded.seq()).isNull();
        assertThat(forwarded.ballId()).isEqualTo(ballId);
        assertThat(forwarded.ballSeq()).isEqualTo(42L);
        assertThat(forwarded.text()).isEqualTo("Cracking cover drive!");
    }

    @Test
    void ignoresMalformedOrIncompletePayloadsSafely() {
        byte[] channel = "krikbuzz:match:demo".getBytes(StandardCharsets.UTF_8);

        assertThatCode(() -> subscriber.onMessage(new DefaultMessage(channel, "{bad-json".getBytes(StandardCharsets.UTF_8)), null))
                .doesNotThrowAnyException();
        assertThatCode(() -> subscriber.onMessage(new DefaultMessage(channel, "{\"type\":\"chat\"}".getBytes(StandardCharsets.UTF_8)), null))
                .doesNotThrowAnyException();
        assertThatCode(() -> subscriber.onMessage(new DefaultMessage(channel, new byte[0]), null))
                .doesNotThrowAnyException();

        verifyNoInteractions(registry);
    }
}
