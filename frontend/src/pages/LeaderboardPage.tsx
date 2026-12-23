import { useCallback, useEffect, useState } from 'react';
import { getGlobalLeaderboard, getMatchLeaderboard } from '../services/predictionService';
import type { LeaderboardEntryDto } from '../types/prediction';

export function LeaderboardPage() {
  const [scope, setScope] = useState<'demo' | 'global'>('demo');
  const [entries, setEntries] = useState<LeaderboardEntryDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = scope === 'demo' ? await getMatchLeaderboard('demo') : await getGlobalLeaderboard();
      setEntries(data.leaderboard);
    } catch {
      setError('Unable to load leaderboard right now.');
    } finally {
      setLoading(false);
    }
  }, [scope]);

  useEffect(() => {
    void load();
  }, [load]);

  return (
    <section className="mx-auto max-w-4xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-100">Prediction Leaderboard</h1>
          <p className="mt-1 text-sm text-slate-400">
            Ranked by total points, exact hits, and earliest scoring time. Accuracy reflects exact
            predictions only.
          </p>
        </div>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => setScope('demo')}
            className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${
              scope === 'demo'
                ? 'bg-emerald-500 text-slate-950'
                : 'border border-slate-700 text-slate-300 hover:bg-slate-800'
            }`}
          >
            Demo Match
          </button>
          <button
            type="button"
            onClick={() => setScope('global')}
            className={`rounded-lg px-3 py-1.5 text-xs font-semibold ${
              scope === 'global'
                ? 'bg-emerald-500 text-slate-950'
                : 'border border-slate-700 text-slate-300 hover:bg-slate-800'
            }`}
          >
            Global
          </button>
        </div>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900 p-6">
        {loading ? (
          <p className="text-sm text-slate-400">Loading leaderboard...</p>
        ) : error ? (
          <p className="text-sm text-rose-400">{error}</p>
        ) : entries.length === 0 ? (
          <p className="text-sm text-slate-400">No scored predictions yet.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 text-xs uppercase text-slate-400">
                <tr>
                  <th className="py-2 pr-3">Rank</th>
                  <th className="py-2 pr-3">Fan</th>
                  <th className="py-2 pr-3">Points</th>
                  <th className="py-2 pr-3">Exact Hits</th>
                  <th className="py-2 pr-3">Adjacent Hits</th>
                  <th className="py-2">Exact Accuracy</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {entries.map((entry) => (
                  <tr key={entry.userId}>
                    <td className="py-2.5 pr-3 font-semibold text-emerald-400">#{entry.rank}</td>
                    <td className="py-2.5 pr-3 font-medium text-slate-100">{entry.name}</td>
                    <td className="py-2.5 pr-3 font-bold text-slate-100">{entry.totalPoints}</td>
                    <td className="py-2.5 pr-3 text-slate-300">{entry.exactHits}</td>
                    <td className="py-2.5 pr-3 text-slate-300">{entry.adjacentHits}</td>
                    <td className="py-2.5 text-slate-300">{entry.accuracyPct.toFixed(2)}%</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
