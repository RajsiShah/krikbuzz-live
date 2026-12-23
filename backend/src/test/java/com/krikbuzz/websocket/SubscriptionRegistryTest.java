package com.krikbuzz.websocket;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionRegistryTest {

    @Test
    void replaysHistoryDrainsOverlapBufferWithoutDuplicatesAndTransitionsToLive() {
        SubscriptionRegistry registry = new SubscriptionRegistry();
        List<WsEvent> received = new ArrayList<>();

        // 1. Register FIRST in REPLAYING state starting at since=100
        SubscriptionRegistry.SessionState state = registry.register(
                "s1", "demo", 100L, received::add, () -> {});
        assertThat(state.getMode()).isEqualTo(SubscriptionRegistry.Mode.REPLAYING);
        assertThat(registry.getActiveSessionCount("demo")).isEqualTo(1);

        // 2. Simulate live events arriving DURING DB replay (102 overlaps history, 103 is newer, 104 arrives out of order test)
        registry.publish(WsEvent.ball("demo", 104L, null, null));
        registry.publish(WsEvent.ball("demo", 102L, null, null));
        registry.publish(WsEvent.ball("demo", 103L, null, null));
        assertThat(state.getPendingCount()).isEqualTo(3);

        // 3. Complete replay with DB rows [101, 102]
        registry.completeReplay(state, List.of(
                WsEvent.ball("demo", 102L, null, null),
                WsEvent.ball("demo", 101L, null, null)
        ));

        assertThat(state.getMode()).isEqualTo(SubscriptionRegistry.Mode.LIVE);
        assertThat(state.getPendingCount()).isZero();
        assertThat(state.getLastSentSeq()).isEqualTo(104L);

        // 4. Verify strict ascending order, zero duplicates, and sync_complete watermark
        assertThat(received).extracting(WsEvent::type)
                .containsExactly("ball", "ball", "ball", "ball", "sync_complete");
        assertThat(received.subList(0, 4)).extracting(WsEvent::seq)
                .containsExactly(101L, 102L, 103L, 104L);
        assertThat(received.get(4).lastSeq()).isEqualTo(104L);

        // 5. Duplicate live event is ignored; newer live event is delivered
        registry.publish(WsEvent.ball("demo", 104L, null, null));
        registry.publish(WsEvent.ball("demo", 105L, null, null));

        assertThat(received).hasSize(6);
        assertThat(received.get(5).seq()).isEqualTo(105L);
    }

    @Test
    void enforcesBoundedBufferOverflowAndCleansUpSession() {
        SubscriptionRegistry registry = new SubscriptionRegistry(3);
        AtomicBoolean overflowClosed = new AtomicBoolean(false);
        List<WsEvent> received = new ArrayList<>();

        registry.register("slow", "demo", 0L, received::add, () -> overflowClosed.set(true));

        registry.publish(WsEvent.ball("demo", 1L, null, null));
        registry.publish(WsEvent.ball("demo", 2L, null, null));
        registry.publish(WsEvent.ball("demo", 3L, null, null));
        assertThat(overflowClosed.get()).isFalse();

        // 4th event overflows the 3-event buffer
        registry.publish(WsEvent.ball("demo", 4L, null, null));
        assertThat(overflowClosed.get()).isTrue();
        assertThat(registry.getActiveSessionCount("demo")).isZero();
    }

    @Test
    void unregisterRemovesSessionAndClearsBuffer() {
        SubscriptionRegistry registry = new SubscriptionRegistry();
        SubscriptionRegistry.SessionState state = registry.register(
                "s2", "demo", 10L, event -> {}, () -> {});
        registry.publish(WsEvent.ball("demo", 11L, null, null));
        assertThat(state.getPendingCount()).isEqualTo(1);

        registry.unregister("demo", "s2");
        assertThat(registry.getActiveSessionCount("demo")).isZero();
        assertThat(state.getMode()).isEqualTo(SubscriptionRegistry.Mode.CLOSED);
        assertThat(state.getPendingCount()).isZero();
    }
}
