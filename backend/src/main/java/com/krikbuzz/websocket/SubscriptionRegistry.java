package com.krikbuzz.websocket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * Thread-safe per-match subscription registry implementing race-free REPLAYING -> LIVE transition.
 * Never holds a global lock during DB queries or network sends.
 */
@Component
public class SubscriptionRegistry {

    public static final int DEFAULT_MAX_BUFFER_SIZE = 500;
    private static final Logger log = LoggerFactory.getLogger(SubscriptionRegistry.class);

    private final int maxBufferSize;
    private final ConcurrentMap<String, ConcurrentMap<String, SessionState>> rooms = new ConcurrentHashMap<>();

    public SubscriptionRegistry() {
        this(DEFAULT_MAX_BUFFER_SIZE);
    }

    public SubscriptionRegistry(int maxBufferSize) {
        this.maxBufferSize = maxBufferSize;
    }

    public SessionState register(
            String sessionId,
            String matchId,
            long sinceSeq,
            Consumer<WsEvent> sender,
            Runnable onOverflow
    ) {
        SessionState state = new SessionState(sessionId, matchId, sinceSeq, sender, onOverflow);
        rooms.computeIfAbsent(matchId, ignored -> new ConcurrentHashMap<>()).put(sessionId, state);
        return state;
    }

    public void unregister(String matchId, String sessionId) {
        if (matchId == null || sessionId == null) {
            return;
        }
        ConcurrentMap<String, SessionState> room = rooms.get(matchId);
        if (room != null) {
            SessionState removed = room.remove(sessionId);
            if (removed != null) {
                synchronized (removed.lock) {
                    removed.mode = Mode.CLOSED;
                    removed.pendingBuffer.clear();
                }
            }
            if (room.isEmpty()) {
                rooms.remove(matchId, room);
            }
        }
    }

    public int getActiveSessionCount(String matchId) {
        ConcurrentMap<String, SessionState> room = rooms.get(matchId);
        return room == null ? 0 : room.size();
    }

    public void publish(WsEvent event) {
        ConcurrentMap<String, SessionState> room = rooms.get(event.matchId());
        if (room == null || room.isEmpty()) {
            return;
        }

        for (SessionState state : room.values()) {
            boolean overflowed = false;
            boolean sendFailed = false;

            synchronized (state.lock) {
                if (state.mode == Mode.CLOSED) {
                    continue;
                }
                if (state.mode == Mode.REPLAYING) {
                    if (state.pendingBuffer.size() >= maxBufferSize) {
                        state.mode = Mode.CLOSED;
                        state.pendingBuffer.clear();
                        overflowed = true;
                    } else {
                        state.pendingBuffer.addLast(event);
                    }
                } else {
                    sendFailed = !deliverLocked(state, event);
                }
            }

            if (overflowed) {
                log.warn("WebSocket replay buffer overflow for matchId={} sessionId={}; closing for resync.",
                        state.matchId, state.sessionId);
                unregister(state.matchId, state.sessionId);
                safeRun(state.onOverflow);
            } else if (sendFailed) {
                unregister(state.matchId, state.sessionId);
            }
        }
    }

    /**
     * Completes replay for a registered session:
     * 1. Sends historical DB events in ascending seq order.
     * 2. Under the per-session lock, drains pending buffered events in ascending seq order,
     *    discarding any event with seq <= lastSentSeq.
     * 3. Atomically flips state to LIVE and sends sync_complete with final lastSeq.
     */
    public void completeReplay(SessionState state, List<WsEvent> historicalEvents) {
        List<WsEvent> orderedHistory = new ArrayList<>(historicalEvents);
        orderedHistory.sort(eventOrder());

        for (WsEvent event : orderedHistory) {
            synchronized (state.lock) {
                if (state.mode == Mode.CLOSED) {
                    return;
                }
                if (!deliverLocked(state, event)) {
                    unregister(state.matchId, state.sessionId);
                    return;
                }
            }
        }

        synchronized (state.lock) {
            if (state.mode == Mode.CLOSED) {
                return;
            }
            while (!state.pendingBuffer.isEmpty()) {
                List<WsEvent> batch = new ArrayList<>(state.pendingBuffer);
                state.pendingBuffer.clear();
                batch.sort(eventOrder());
                for (WsEvent buffered : batch) {
                    if (!deliverLocked(state, buffered)) {
                        unregister(state.matchId, state.sessionId);
                        return;
                    }
                }
            }
            state.mode = Mode.LIVE;
            try {
                state.sender.accept(WsEvent.syncComplete(state.matchId, state.lastSentSeq));
            } catch (RuntimeException ex) {
                log.debug("Failed to send sync_complete for sessionId={}: {}", state.sessionId, ex.getMessage());
                state.mode = Mode.CLOSED;
                unregister(state.matchId, state.sessionId);
            }
        }
    }

    private boolean deliverLocked(SessionState state, WsEvent event) {
        if (event.seq() != null && event.seq() <= state.lastSentSeq) {
            return true;
        }
        try {
            state.sender.accept(event);
            if (event.seq() != null) {
                state.lastSentSeq = event.seq();
            }
            return true;
        } catch (RuntimeException ex) {
            log.debug("WebSocket send failed for matchId={} sessionId={}: {}",
                    state.matchId, state.sessionId, ex.getMessage());
            state.mode = Mode.CLOSED;
            state.pendingBuffer.clear();
            return false;
        }
    }

    private Comparator<WsEvent> eventOrder() {
        return Comparator.comparing(WsEvent::seq, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private void safeRun(Runnable runnable) {
        if (runnable == null) {
            return;
        }
        try {
            runnable.run();
        } catch (RuntimeException ex) {
            log.debug("Error running overflow handler: {}", ex.getMessage());
        }
    }

    public enum Mode {
        REPLAYING,
        LIVE,
        CLOSED
    }

    public static final class SessionState {
        private final String sessionId;
        private final String matchId;
        private final Consumer<WsEvent> sender;
        private final Runnable onOverflow;
        private final Object lock = new Object();
        private final Deque<WsEvent> pendingBuffer = new ArrayDeque<>();
        private Mode mode = Mode.REPLAYING;
        private long lastSentSeq;

        SessionState(
                String sessionId,
                String matchId,
                long sinceSeq,
                Consumer<WsEvent> sender,
                Runnable onOverflow
        ) {
            this.sessionId = sessionId;
            this.matchId = matchId;
            this.lastSentSeq = sinceSeq;
            this.sender = sender;
            this.onOverflow = onOverflow;
        }

        public String getSessionId() {
            return sessionId;
        }

        public String getMatchId() {
            return matchId;
        }

        public Mode getMode() {
            synchronized (lock) {
                return mode;
            }
        }

        public long getLastSentSeq() {
            synchronized (lock) {
                return lastSentSeq;
            }
        }

        public int getPendingCount() {
            synchronized (lock) {
                return pendingBuffer.size();
            }
        }
    }
}
