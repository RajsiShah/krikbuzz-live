import { useCallback, useEffect, useRef, useState } from 'react';
import { AdminSimulatePanel } from '../components/admin/AdminSimulatePanel';
import { AskMatchPanel } from '../components/ask/AskMatchPanel';
import { FanChatPanel } from '../components/chat/FanChatPanel';
import { BallFeed } from '../components/feed/BallFeed';
import { ConnectionBanner } from '../components/layout/ConnectionBanner';
import { LeaderboardPanel } from '../components/leaderboard/LeaderboardPanel';
import { PredictionPanel } from '../components/predictions/PredictionPanel';
import { LiveScoreboard } from '../components/scoreboard/LiveScoreboard';
import { InningsSummaryCard } from '../components/summary/InningsSummaryCard';
import { ErrorBanner, LoadingBlock } from '../components/ui/StateViews';
import { useAuth } from '../hooks/useAuth';
import { useMatchWebSocket } from '../hooks/useMatchWebSocket';
import { getRecentChat } from '../services/chatService';
import { getBallsSince, getInningsSummaries, getMatches } from '../services/matchService';
import type { ChatMessageDto } from '../types/chat';
import type { InningsSummaryDto, MatchDto } from '../types/match';
import type { BallPayload, ScoreboardPayload } from '../types/ws';
import { mergeChatMessages } from '../utils/chatMerge';
import { mergeInningsSummaries } from '../utils/summaryMerge';

const DEMO_MATCH_ID = 'demo';

type RightTab = 'predict' | 'leaderboard' | 'chat' | 'ask';
type MobileTab = 'feed' | RightTab;

const RIGHT_TABS: { id: RightTab; label: string }[] = [
  { id: 'predict', label: 'Predict' },
  { id: 'leaderboard', label: 'Table' },
  { id: 'chat', label: 'Chat' },
  { id: 'ask', label: 'Ask AI' },
];

const MOBILE_TABS: { id: MobileTab; label: string }[] = [
  { id: 'feed', label: 'Feed' },
  ...RIGHT_TABS,
];

interface BootstrapData {
  match: MatchDto;
  balls: BallPayload[];
  bootstrapSeq: number;
  chatMessages: ChatMessageDto[];
  summaries: InningsSummaryDto[];
}

export function MatchCentrePage() {
  const [bootstrap, setBootstrap] = useState<BootstrapData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadBootstrap = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [matchesRes, ballsRes, chatRes, summariesRes] = await Promise.all([
        getMatches(),
        getBallsSince(DEMO_MATCH_ID, 0),
        getRecentChat(DEMO_MATCH_ID, 50).catch(() => ({ matchId: DEMO_MATCH_ID, messages: [] })),
        getInningsSummaries(DEMO_MATCH_ID).catch(() => ({ matchId: DEMO_MATCH_ID, summaries: [] })),
      ]);

      const demoMatch = matchesRes.matches.find((m) => m.id === DEMO_MATCH_ID) ?? matchesRes.matches[0];
      if (!demoMatch) {
        setError('Demo match not found.');
        return;
      }

      const sortedBalls = [...ballsRes.balls].sort((a, b) => a.seq - b.seq);
      const maxBallSeq = sortedBalls.length > 0 ? sortedBalls[sortedBalls.length - 1].seq : 0;

      setBootstrap({
        match: demoMatch,
        balls: sortedBalls,
        bootstrapSeq: maxBallSeq,
        chatMessages: chatRes.messages,
        summaries: mergeInningsSummaries([], summariesRes.summaries),
      });
    } catch {
      setError('Unable to connect to Krikbuzz Live backend. Ensure port 8080 is running.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadBootstrap();
  }, [loadBootstrap]);

  if (loading) {
    return (
      <div className="space-y-4">
        <LoadingBlock label="Loading live match centre" />
        <LoadingBlock label="Loading ball feed" />
      </div>
    );
  }

  if (error || !bootstrap) {
    return <ErrorBanner message={error || 'Unable to load match data.'} onRetry={() => void loadBootstrap()} />;
  }

  // Mount MatchCentreLive ONLY AFTER bootstrap finishes so useMatchWebSocket
  // initializes lastSeqRef directly with the exact bootstrapSeq.
  return <MatchCentreLive initial={bootstrap} />;
}

function MatchCentreLive({ initial }: { initial: BootstrapData }) {
  const { user } = useAuth();
  const [scoreboard, setScoreboard] = useState<ScoreboardPayload>(initial.match.scoreboard);
  const [balls, setBalls] = useState<BallPayload[]>(initial.balls);
  const [commentaryByBallId, setCommentaryByBallId] = useState<Record<string, string>>({});
  const [chatMessages, setChatMessages] = useState<ChatMessageDto[]>(initial.chatMessages);
  const [summaries, setSummaries] = useState<InningsSummaryDto[]>(initial.summaries);
  const [leaderboardRefresh, setLeaderboardRefresh] = useState(0);

  // Single shared tab state ensures ZERO duplicate component instances across mobile/desktop.
  const [activeTab, setActiveTab] = useState<MobileTab>('feed');
  const activeRightTab: RightTab = activeTab === 'feed' ? 'predict' : activeTab;

  const isMountedRef = useRef(true);
  const syncRequestIdRef = useRef(0);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  const appendUniqueChat = useCallback((incoming: ChatMessageDto) => {
    setChatMessages((prev) => mergeChatMessages(prev, [incoming]));
  }, []);

  const syncChatHistory = useCallback(async () => {
    const requestId = ++syncRequestIdRef.current;
    try {
      const res = await getRecentChat(initial.match.id, 50);
      if (!isMountedRef.current || requestId !== syncRequestIdRef.current) {
        return;
      }
      setChatMessages((prev) => mergeChatMessages(prev, res.messages));
    } catch {
      // Keep existing live chat state intact if background reconciliation fails.
    }
  }, [initial.match.id]);

  const { connectionState, lastSeq, reconnect } = useMatchWebSocket({
    matchId: initial.match.id,
    initialSeq: initial.bootstrapSeq,
    onBall: (event) => {
      setScoreboard(event.scoreboard);
      setBalls((prev) => (prev.some((b) => b.seq === event.seq) ? prev : [...prev, event.ball]));
    },
    onSyncComplete: () => {
      void syncChatHistory();
    },
    onCommentary: (event) => {
      setCommentaryByBallId((prev) =>
        prev[event.ballId] ? prev : { ...prev, [event.ballId]: event.text }
      );
    },
    onChat: (event) => appendUniqueChat(event.message),
    onInningsSummary: (event) => {
      setSummaries((prev) =>
        mergeInningsSummaries(prev, [
          {
            id: `${event.matchId}:${event.cycleNumber}:${event.innings}`,
            matchId: event.matchId,
            cycleNumber: event.cycleNumber,
            innings: event.innings,
            highlights: event.highlights,
            provider: event.provider,
            createdAt: new Date().toISOString(),
          },
        ])
      );
    },
    onLeaderboardUpdated: () => setLeaderboardRefresh((n) => n + 1),
  });

  // Render the active right-column panel ONCE only.
  const activePanel = (() => {
    switch (activeRightTab) {
      case 'predict':
        return (
          <PredictionPanel
            matchId={initial.match.id}
            scoreboard={scoreboard}
            totalOversLimit={initial.match.totalOversLimit}
            refreshSignal={leaderboardRefresh}
          />
        );
      case 'leaderboard':
        return <LeaderboardPanel matchId={initial.match.id} refreshSignal={leaderboardRefresh} />;
      case 'chat':
        return (
          <FanChatPanel
            matchId={initial.match.id}
            messages={chatMessages}
            onMessageSent={appendUniqueChat}
          />
        );
      case 'ask':
        return <AskMatchPanel matchId={initial.match.id} />;
    }
  })();

  return (
    <div className="space-y-4 pb-20 lg:pb-6">
      <ConnectionBanner state={connectionState} lastSeq={lastSeq} onReconnect={reconnect} />

      <LiveScoreboard match={initial.match} scoreboard={scoreboard} />

      <InningsSummaryCard summaries={summaries} />

      {user?.role === 'ADMIN' && <AdminSimulatePanel matchId={initial.match.id} />}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Ball-by-Ball Feed: always visible on desktop; visible when 'feed' tab selected on mobile */}
        <div className={`${activeTab === 'feed' ? 'block' : 'hidden'} lg:col-span-7 lg:block`}>
          <BallFeed balls={balls} commentaryByBallId={commentaryByBallId} />
        </div>

        {/* Right Interactive Panel: always visible on desktop; visible when non-feed tab selected on mobile */}
        <div className={`${activeTab === 'feed' ? 'hidden' : 'block'} lg:col-span-5 lg:block`}>
          <section
            className="rounded-2xl border border-slate-800 bg-slate-900 p-4 sm:p-5"
            aria-label="Interactive match panel"
          >
            {/* Desktop tab bar */}
            <div className="mb-4 hidden gap-1.5 rounded-xl bg-slate-950 p-1 lg:grid lg:grid-cols-4" role="tablist">
              {RIGHT_TABS.map((t) => {
                const selected = activeRightTab === t.id;
                return (
                  <button
                    key={t.id}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    onClick={() => setActiveTab(t.id)}
                    className={`rounded-lg py-2 text-xs font-semibold transition focus:outline-none focus:ring-2 focus:ring-emerald-400 ${
                      selected
                        ? 'bg-emerald-500 text-slate-950 shadow'
                        : 'text-slate-400 hover:text-slate-200'
                    }`}
                  >
                    {t.label}
                  </button>
                );
              })}
            </div>

            {activePanel}
          </section>
        </div>
      </div>

      {/* Mobile sticky bottom tab bar */}
      <nav
        className="fixed inset-x-0 bottom-0 z-30 border-t border-slate-800 bg-slate-950/95 backdrop-blur lg:hidden"
        aria-label="Match dashboard tabs"
      >
        <div className="mx-auto grid max-w-lg grid-cols-5">
          {MOBILE_TABS.map((t) => {
            const selected = activeTab === t.id;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => setActiveTab(t.id)}
                className={`py-3 text-xs font-semibold transition focus:outline-none focus:ring-2 focus:ring-inset focus:ring-emerald-400 ${
                  selected ? 'text-emerald-400 border-t-2 border-emerald-400' : 'text-slate-400'
                }`}
              >
                {t.label}
              </button>
            );
          })}
        </div>
      </nav>
    </div>
  );
}
