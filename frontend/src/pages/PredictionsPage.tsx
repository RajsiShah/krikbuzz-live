import { useCallback, useEffect, useState, type FormEvent } from 'react';
import axios from 'axios';
import { getMyMatchPredictions, submitPrediction } from '../services/predictionService';
import type { PredictionBucket, PredictionDto } from '../types/prediction';

const MATCH_ID = 'demo';
const BUCKETS: { value: PredictionBucket; label: string }[] = [
  { value: '0-5', label: '0–5 runs' },
  { value: '6-10', label: '6–10 runs' },
  { value: '11+', label: '11+ runs' },
];

export function PredictionsPage() {
  const [innings, setInnings] = useState(1);
  const [over, setOver] = useState(1);
  const [bucket, setBucket] = useState<PredictionBucket>('6-10');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const [predictions, setPredictions] = useState<PredictionDto[]>([]);
  const [loadingList, setLoadingList] = useState(true);
  const [listError, setListError] = useState<string | null>(null);

  const loadPredictions = useCallback(async () => {
    setLoadingList(true);
    setListError(null);
    try {
      const data = await getMyMatchPredictions(MATCH_ID, 0, 20);
      setPredictions(data.predictions);
    } catch {
      setListError('Unable to load your predictions right now.');
    } finally {
      setLoadingList(false);
    }
  }, []);

  useEffect(() => {
    void loadPredictions();
  }, [loadPredictions]);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (submitting) return;
    setError(null);
    setSuccess(null);
    setSubmitting(true);
    try {
      const created = await submitPrediction(MATCH_ID, { innings, over, bucket });
      setSuccess(`Prediction submitted for Innings ${created.innings}, Over ${created.over} (${created.bucket}).`);
      await loadPredictions();
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        const status = err.response?.status;
        if (status === 403) {
          setError(message || 'Only FAN accounts can submit predictions.');
        } else if (status === 409) {
          setError(message || 'This over is locked or you already submitted a prediction.');
        } else if (status === 400) {
          setError(message || 'Invalid prediction details.');
        } else {
          setError(message || 'Could not submit prediction.');
        }
      } else {
        setError('Could not submit prediction. Please try again.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <section className="mx-auto max-w-3xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-100">Over Predictions</h1>
        <p className="mt-1 text-sm text-slate-400">
          Predict total runs in an upcoming over before the first delivery is bowled. Exact = 10 pts,
          Adjacent = 3 pts, Opposite = 0 pts.
        </p>
      </div>

      <form
        onSubmit={handleSubmit}
        className="rounded-xl border border-slate-800 bg-slate-900 p-6 space-y-4"
      >
        <div className="grid grid-cols-2 gap-4">
          <div>
            <label htmlFor="pred-innings" className="block text-sm font-medium text-slate-300">
              Innings
            </label>
            <select
              id="pred-innings"
              value={innings}
              onChange={(e) => setInnings(Number(e.target.value))}
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100"
            >
              <option value={1}>Innings 1</option>
              <option value={2}>Innings 2</option>
            </select>
          </div>
          <div>
            <label htmlFor="pred-over" className="block text-sm font-medium text-slate-300">
              Over (1–20)
            </label>
            <input
              id="pred-over"
              type="number"
              min={1}
              max={20}
              value={over}
              onChange={(e) => setOver(Number(e.target.value))}
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100"
            />
          </div>
        </div>

        <fieldset>
          <legend className="text-sm font-medium text-slate-300">Predicted Runs Bucket</legend>
          <div className="mt-2 grid grid-cols-3 gap-3">
            {BUCKETS.map((b) => (
              <button
                key={b.value}
                type="button"
                onClick={() => setBucket(b.value)}
                className={`rounded-lg border px-3 py-2.5 text-sm font-semibold transition ${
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

        {error && (
          <p className="rounded-lg border border-rose-500/30 bg-rose-950/40 px-3 py-2 text-sm text-rose-300" role="alert">
            {error}
          </p>
        )}
        {success && (
          <p className="rounded-lg border border-emerald-500/30 bg-emerald-950/40 px-3 py-2 text-sm text-emerald-300" role="status">
            {success}
          </p>
        )}

        <button
          type="submit"
          disabled={submitting}
          className="rounded-lg bg-emerald-500 px-5 py-2.5 text-sm font-semibold text-slate-950 transition hover:bg-emerald-400 disabled:opacity-60"
        >
          {submitting ? 'Submitting...' : 'Submit Prediction'}
        </button>
      </form>

      <div className="rounded-xl border border-slate-800 bg-slate-900 p-6">
        <h2 className="text-lg font-semibold text-slate-100">My Predictions</h2>
        {loadingList ? (
          <p className="mt-3 text-sm text-slate-400">Loading predictions...</p>
        ) : listError ? (
          <p className="mt-3 text-sm text-rose-400">{listError}</p>
        ) : predictions.length === 0 ? (
          <p className="mt-3 text-sm text-slate-400">No predictions submitted yet.</p>
        ) : (
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-800 text-xs uppercase text-slate-400">
                <tr>
                  <th className="py-2 pr-3">Cycle</th>
                  <th className="py-2 pr-3">Inn / Over</th>
                  <th className="py-2 pr-3">Bucket</th>
                  <th className="py-2 pr-3">Status</th>
                  <th className="py-2 pr-3">Actual</th>
                  <th className="py-2">Points</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {predictions.map((p) => (
                  <tr key={p.id}>
                    <td className="py-2 pr-3 text-slate-400">#{p.cycleNumber}</td>
                    <td className="py-2 pr-3">
                      {p.innings}.{p.over}
                    </td>
                    <td className="py-2 pr-3 font-medium text-emerald-300">{p.bucket}</td>
                    <td className="py-2 pr-3 text-slate-300">{p.scored ? 'Scored' : 'Pending'}</td>
                    <td className="py-2 pr-3 text-slate-300">{p.actualRuns ?? '—'}</td>
                    <td className="py-2 font-semibold text-slate-100">{p.pointsAwarded ?? '—'}</td>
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
