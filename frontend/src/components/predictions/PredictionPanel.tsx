import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { Link } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { getMyMatchPredictions, submitPrediction } from '../../services/predictionService';
import type { PredictionBucket, PredictionDto } from '../../types/prediction';
import type { ScoreboardPayload } from '../../types/ws';
import { EmptyState, ErrorBanner, LoadingBlock } from '../ui/StateViews';

const BUCKETS: { value: PredictionBucket; label: string }[] = [
  { value: '0-5', label: '0–5' },
  { value: '6-10', label: '6–10' },
  { value: '11+', label: '11+' },
];

interface PredictionPanelProps {
  matchId: string;
  scoreboard: ScoreboardPayload;
  totalOversLimit: number;
  refreshSignal: number;
}

export function PredictionPanel({
  matchId,
  scoreboard,
  totalOversLimit,
  refreshSignal,
}: PredictionPanelProps) {
  const { isAuthenticated, user } = useAuth();
  const nextUpcomingOver = Math.min(totalOversLimit, scoreboard.currentOver + 1);

  const [over, setOver] = useState<number>(nextUpcomingOver);
  const [bucket, setBucket] = useState<PredictionBucket>('6-10');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [predictions, setPredictions] = useState<PredictionDto[]>([]);
  const [loading, setLoading] = useState(false);
  const [listError, setListError] = useState<string | null>(null);

  useEffect(() => {
    if (over <= scoreboard.currentOver && nextUpcomingOver <= totalOversLimit) {
      setOver(nextUpcomingOver);
    }
  }, [scoreboard.currentOver, nextUpcomingOver, over, totalOversLimit]);

  const loadPredictions = useCallback(async () => {
    if (!isAuthenticated || user?.role !== 'FAN') {
      return;
    }
    setLoading(true);
    setListError(null);
    try {
      const data = await getMyMatchPredictions(matchId, 0, 20);
      setPredictions(data.predictions);
    } catch {
      setListError('Unable to load your predictions.');
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated, matchId, user?.role]);

  useEffect(() => {
    void loadPredictions();
  }, [loadPredictions, refreshSignal]);

  const isMatchLive = scoreboard.status === 'LIVE';
  const isLocked = !isMatchLive || over <= scoreboard.currentOver;

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (submitting || isLocked) return;
    setError(null);
    setSuccess(null);
    setSubmitting(true);
    try {
      const created = await submitPrediction(matchId, {
        innings: scoreboard.innings,
        over,
        bucket,
      });
      setSuccess(`Submitted: Inn ${created.innings}, Over ${created.over} (${created.bucket}).`);
      await loadPredictions();
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        setError(message || 'Could not submit prediction.');
      } else {
        setError('Could not submit prediction.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  if (!isAuthenticated) {
    return (
      <div className="space-y-3 text-center py-6">
        <p className="text-sm text-slate-300">Log in as a fan to predict upcoming overs.</p>
        <Link
          to="/login"
          className="inline-block rounded-lg bg-emerald-500 px-4 py-2 text-xs font-semibold text-slate-950 hover:bg-emerald-400"
        >
          Log in to Predict
        </Link>
      </div>
    );
  }

  if (user?.role === 'ADMIN') {
    return (
      <EmptyState
        title="Admin accounts cannot predict"
        description="Only FAN accounts can participate in over predictions."
      />
    );
  }

  return (
    <div className="space-y-4">
      <form onSubmit={handleSubmit} className="space-y-3">
        <div className="flex items-center justify-between gap-2 text-xs">
          <span className="text-slate-400">
            Innings <strong className="text-slate-200">{scoreboard.innings}</strong> • Over to predict:
          </span>
          <input
            type="number"
            aria-label="Over number"
            min={1}
            max={totalOversLimit}
            value={over}
            onChange={(e) => setOver(Number(e.target.value))}
            className="w-16 rounded-lg border border-slate-700 bg-slate-950 px-2 py-1 text-center text-sm font-semibold tabular-nums text-slate-100 focus:border-emerald-400 focus:outline-none focus:ring-1 focus:ring-emerald-400"
          />
        </div>

        <fieldset>
          <legend className="mb-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            Runs Bucket (Exact 10 • Adjacent 3 • Miss 0)
          </legend>
          <div className="grid grid-cols-3 gap-2">
            {BUCKETS.map((b) => (
              <button
                key={b.value}
                type="button"
                onClick={() => setBucket(b.value)}
                className={`rounded-lg border px-2 py-2.5 text-sm font-bold transition focus:outline-none focus:ring-2 focus:ring-emerald-400 ${
                  bucket === b.value
                    ? 'border-emerald-400 bg-emerald-500/20 text-emerald-300'
                    : 'border-slate-700 bg-slate-950 text-slate-300 hover:border-slate-500'
                }`}
              >
                {b.label}
              </button>
            ))}
          </div>
        </fieldset>

        {isLocked && (
          <p className="rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-1.5 text-xs text-amber-200" role="status">
            {isMatchLive
              ? `Over ${over} has started or passed — choose over ${nextUpcomingOver}+.`
              : `Predictions are locked during ${scoreboard.status.replace('_', ' ')}.`}
          </p>
        )}

        {error && <ErrorBanner message={error} />}
        {success && (
          <p className="rounded-lg border border-emerald-500/30 bg-emerald-950/40 px-3 py-2 text-xs text-emerald-300" role="status">
            {success}
          </p>
        )}

        <button
          type="submit"
          disabled={submitting || isLocked}
          className="w-full rounded-lg bg-emerald-500 px-4 py-2 text-sm font-semibold text-slate-950 transition hover:bg-emerald-400 disabled:cursor-not-allowed disabled:opacity-50"
        >
          {submitting ? 'Submitting...' : isLocked ? 'Locked' : `Predict Over ${over} (${bucket})`}
        </button>
      </form>

      <div className="border-t border-slate-800 pt-3">
        <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-slate-400">
          Your Predictions
        </h3>
        {loading ? (
          <LoadingBlock label="Loading predictions" />
        ) : listError ? (
          <ErrorBanner message={listError} onRetry={() => void loadPredictions()} />
        ) : predictions.length === 0 ? (
          <EmptyState title="No predictions yet" description="Pick a bucket above before the next over starts." />
        ) : (
          <ul className="max-h-56 space-y-1.5 overflow-y-auto pr-1 text-xs">
            {predictions.map((p) => (
              <li
                key={p.id}
                className="flex items-center justify-between rounded-lg border border-slate-800/80 bg-slate-950/60 px-3 py-2"
              >
                <span className="text-slate-300">
                  Inn {p.innings}.{p.over} • <strong className="text-emerald-300">{p.bucket}</strong>
                </span>
                <span className="font-semibold tabular-nums text-slate-200">
                  {p.scored ? `${p.pointsAwarded} pts (${p.actualRuns} runs)` : 'Pending'}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
