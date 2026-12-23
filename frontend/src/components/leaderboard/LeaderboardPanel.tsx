import { useCallback, useEffect, useState } from 'react';
import { useAuth } from '../../hooks/useAuth';
import { getMatchLeaderboard } from '../../services/predictionService';
import type { LeaderboardEntryDto } from '../../types/prediction';
import { EmptyState, ErrorBanner, LoadingBlock } from '../ui/StateViews';

interface LeaderboardPanelProps {
  matchId: string;
  refreshSignal: number;
}

export function LeaderboardPanel({ matchId, refreshSignal }: LeaderboardPanelProps) {
  const { user } = useAuth();
  const [entries, setEntries] = useState<LeaderboardEntryDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await getMatchLeaderboard(matchId, 0, 20);
      setEntries(data.leaderboard);
    } catch {
      setError('Unable to load leaderboard.');
    } finally {
      setLoading(false);
    }
  }, [matchId]);

  useEffect(() => {
    void load();
  }, [load, refreshSignal]);

  if (loading && entries.length === 0) {
    return <LoadingBlock label="Loading leaderboard" />;
  }

  if (error) {
    return <ErrorBanner message={error} onRetry={() => void load()} />;
  }

  if (entries.length === 0) {
    return (
      <EmptyState
        title="No scores yet"
        description="Leaderboard updates automatically when an over finishes."
      />
    );
  }

  return (
    <div className="space-y-2">
      <div className="overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead className="border-b border-slate-800 uppercase tracking-wider text-slate-500">
            <tr>
              <th className="py-2 pr-2">#</th>
              <th className="py-2 pr-2">Fan</th>
              <th className="py-2 pr-2 text-right">Pts</th>
              <th className="py-2 pr-2 text-right">Exact</th>
              <th className="py-2 text-right">Acc%</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800/70">
            {entries.map((entry) => {
              const isMe = user?.id === entry.userId;
              return (
                <tr key={entry.userId} className={isMe ? 'bg-emerald-500/10' : undefined}>
                  <td className="py-2 pr-2 font-bold tabular-nums text-emerald-400">
                    {entry.rank}
                  </td>
                  <td className="py-2 pr-2 font-medium text-slate-100">
                    {entry.name} {isMe && <span className="text-[10px] text-emerald-300">(you)</span>}
                  </td>
                  <td className="py-2 pr-2 text-right font-bold tabular-nums text-white">
                    {entry.totalPoints}
                  </td>
                  <td className="py-2 pr-2 text-right tabular-nums text-slate-300">
                    {entry.exactHits}
                  </td>
                  <td className="py-2 text-right tabular-nums text-slate-400">
                    {entry.accuracyPct.toFixed(0)}%
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <p className="text-[10px] text-slate-500">
        Exact prediction accuracy shown. Tie-breaker: exact hits, then earliest scored time.
      </p>
    </div>
  );
}
