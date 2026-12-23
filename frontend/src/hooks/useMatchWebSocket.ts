import { useCallback, useEffect, useRef, useState } from 'react';
import type {
  BallWsEvent,
  ChatWsEvent,
  CommentaryWsEvent,
  InningsSummaryWsEvent,
  LeaderboardUpdatedWsEvent,
  MatchWsEvent,
  WsConnectionState,
} from '../types/ws';

const DEFAULT_WS_BASE_URL = import.meta.env.VITE_WS_BASE_URL || 'ws://localhost:8080/ws';
const BASE_BACKOFF_MS = 500;
const MAX_BACKOFF_MS = 15_000;

export interface UseMatchWebSocketOptions {
  matchId: string;
  wsBaseUrl?: string;
  initialSeq?: number;
  enabled?: boolean;
  onBall?: (event: BallWsEvent) => void;
  onSyncComplete?: (lastSeq: number) => void;
  onLeaderboardUpdated?: (event: LeaderboardUpdatedWsEvent) => void;
  onChat?: (event: ChatWsEvent) => void;
  onCommentary?: (event: CommentaryWsEvent) => void;
  onInningsSummary?: (event: InningsSummaryWsEvent) => void;
}

export interface UseMatchWebSocketResult {
  connectionState: WsConnectionState;
  lastSeq: number;
  disconnect: () => void;
  reconnect: () => void;
}

function parseWsEvent(raw: string): MatchWsEvent | null {
  try {
    const parsed = JSON.parse(raw) as Partial<MatchWsEvent>;
    if (!parsed || typeof parsed !== 'object' || typeof parsed.type !== 'string') {
      return null;
    }
    if (
      parsed.type === 'ball' &&
      typeof parsed.seq === 'number' &&
      typeof parsed.matchId === 'string' &&
      parsed.ball &&
      parsed.scoreboard
    ) {
      return parsed as BallWsEvent;
    }
    if (
      parsed.type === 'sync_complete' &&
      typeof parsed.matchId === 'string' &&
      typeof parsed.lastSeq === 'number'
    ) {
      return parsed as MatchWsEvent;
    }
    if (
      parsed.type === 'leaderboard_updated' &&
      typeof parsed.matchId === 'string' &&
      typeof parsed.innings === 'number' &&
      typeof parsed.completedOver === 'number'
    ) {
      return parsed as MatchWsEvent;
    }
    if (
      parsed.type === 'chat' &&
      typeof parsed.matchId === 'string' &&
      parsed.message &&
      typeof parsed.message.id === 'string'
    ) {
      return parsed as MatchWsEvent;
    }
    if (
      parsed.type === 'commentary' &&
      typeof parsed.matchId === 'string' &&
      typeof parsed.ballId === 'string' &&
      typeof parsed.ballSeq === 'number' &&
      typeof parsed.text === 'string'
    ) {
      return parsed as MatchWsEvent;
    }
    if (
      parsed.type === 'innings_summary' &&
      typeof parsed.matchId === 'string' &&
      typeof parsed.cycleNumber === 'number' &&
      typeof parsed.innings === 'number' &&
      Array.isArray(parsed.highlights) &&
      typeof parsed.provider === 'string'
    ) {
      return parsed as MatchWsEvent;
    }
    return null;
  } catch {
    return null;
  }
}

export function useMatchWebSocket({
  matchId,
  wsBaseUrl = DEFAULT_WS_BASE_URL,
  initialSeq = 0,
  enabled = true,
  onBall,
  onSyncComplete,
  onLeaderboardUpdated,
  onChat,
  onCommentary,
  onInningsSummary,
}: UseMatchWebSocketOptions): UseMatchWebSocketResult {
  const [connectionState, setConnectionState] = useState<WsConnectionState>('disconnected');
  const [lastSeq, setLastSeq] = useState<number>(initialSeq);

  const lastSeqRef = useRef<number>(initialSeq);
  const wsRef = useRef<WebSocket | null>(null);
  const retryCountRef = useRef<number>(0);
  const retryTimerRef = useRef<number | null>(null);
  const intentionalCloseRef = useRef<boolean>(false);
  const isMountedRef = useRef<boolean>(true);

  const onBallRef = useRef(onBall);
  const onSyncCompleteRef = useRef(onSyncComplete);
  const onLeaderboardUpdatedRef = useRef(onLeaderboardUpdated);
  const onChatRef = useRef(onChat);
  const onCommentaryRef = useRef(onCommentary);
  const onInningsSummaryRef = useRef(onInningsSummary);
  onBallRef.current = onBall;
  onSyncCompleteRef.current = onSyncComplete;
  onLeaderboardUpdatedRef.current = onLeaderboardUpdated;
  onChatRef.current = onChat;
  onCommentaryRef.current = onCommentary;
  onInningsSummaryRef.current = onInningsSummary;

  const clearRetryTimer = useCallback(() => {
    if (retryTimerRef.current !== null) {
      window.clearTimeout(retryTimerRef.current);
      retryTimerRef.current = null;
    }
  }, []);

  const closeSocket = useCallback(() => {
    clearRetryTimer();
    const socket = wsRef.current;
    wsRef.current = null;
    if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) {
      socket.close();
    }
  }, [clearRetryTimer]);

  const connect = useCallback(() => {
    if (!enabled || !matchId || !isMountedRef.current) {
      return;
    }

    // Prevent multiple simultaneous connections.
    if (wsRef.current && (wsRef.current.readyState === WebSocket.OPEN || wsRef.current.readyState === WebSocket.CONNECTING)) {
      return;
    }

    clearRetryTimer();
    intentionalCloseRef.current = false;

    const isRetry = retryCountRef.current > 0;
    setConnectionState(isRetry ? 'reconnecting' : 'connecting');

    const url = new URL(wsBaseUrl);
    url.searchParams.set('matchId', matchId);
    url.searchParams.set('since', String(lastSeqRef.current));

    let socket: WebSocket;
    try {
      socket = new WebSocket(url.toString());
    } catch {
      setConnectionState('disconnected');
      return;
    }

    wsRef.current = socket;

    socket.onopen = () => {
      if (!isMountedRef.current || wsRef.current !== socket) {
        socket.close();
        return;
      }
      setConnectionState('replaying');
    };

    socket.onmessage = (messageEvent) => {
      if (!isMountedRef.current || wsRef.current !== socket || typeof messageEvent.data !== 'string') {
        return;
      }
      const event = parseWsEvent(messageEvent.data);
      if (!event) {
        return;
      }

      if (event.type === 'ball') {
        if (event.seq <= lastSeqRef.current) {
          return;
        }
        try {
          onBallRef.current?.(event);
          // Update watermark ONLY after successful event processing.
          lastSeqRef.current = event.seq;
          setLastSeq(event.seq);
        } catch {
          // Do not advance watermark if handler failed.
        }
        return;
      }

      if (event.type === 'sync_complete') {
        retryCountRef.current = 0;
        if (event.lastSeq > lastSeqRef.current) {
          lastSeqRef.current = event.lastSeq;
          setLastSeq(event.lastSeq);
        }
        setConnectionState('live');
        onSyncCompleteRef.current?.(lastSeqRef.current);
        return;
      }

      if (event.type === 'leaderboard_updated') {
        onLeaderboardUpdatedRef.current?.(event);
        return;
      }

      if (event.type === 'chat') {
        onChatRef.current?.(event);
        return;
      }

      if (event.type === 'commentary') {
        onCommentaryRef.current?.(event);
        return;
      }

      if (event.type === 'innings_summary') {
        onInningsSummaryRef.current?.(event);
      }
    };

    socket.onerror = () => {
      // onclose handles reconnection scheduling cleanly.
    };

    socket.onclose = () => {
      if (wsRef.current === socket) {
        wsRef.current = null;
      }
      if (!isMountedRef.current || intentionalCloseRef.current || !enabled) {
        setConnectionState('disconnected');
        return;
      }

      setConnectionState('reconnecting');
      const attempt = retryCountRef.current;
      retryCountRef.current += 1;
      const exponential = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS * Math.pow(2, attempt));
      const jitter = Math.floor(Math.random() * 250);

      retryTimerRef.current = window.setTimeout(() => {
        connect();
      }, exponential + jitter);
    };
  }, [clearRetryTimer, enabled, matchId, wsBaseUrl]);

  const disconnect = useCallback(() => {
    intentionalCloseRef.current = true;
    closeSocket();
    setConnectionState('disconnected');
  }, [closeSocket]);

  const reconnect = useCallback(() => {
    intentionalCloseRef.current = true;
    closeSocket();
    retryCountRef.current = 0;
    intentionalCloseRef.current = false;
    connect();
  }, [closeSocket, connect]);

  useEffect(() => {
    isMountedRef.current = true;
    if (enabled && matchId) {
      connect();
    }
    return () => {
      isMountedRef.current = false;
      intentionalCloseRef.current = true;
      closeSocket();
    };
  }, [closeSocket, connect, enabled, matchId]);

  return { connectionState, lastSeq, disconnect, reconnect };
}
