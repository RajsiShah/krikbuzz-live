import { useState } from 'react';
import axios from 'axios';
import { simulateDelivery } from '../../services/matchService';
import type { SimulateDeliveryRequest } from '../../types/match';
import { ErrorBanner } from '../ui/StateViews';

const PRESETS: { label: string; payload?: SimulateDeliveryRequest }[] = [
  { label: 'Random' },
  { label: '4', payload: { runsOffBat: 4, extraType: 'NONE', isWicket: false } },
  { label: '6', payload: { runsOffBat: 6, extraType: 'NONE', isWicket: false } },
  { label: 'Wicket', payload: { runsOffBat: 0, extraType: 'NONE', isWicket: true, wicketType: 'BOWLED' } },
  { label: 'WD', payload: { runsOffBat: 0, extraRuns: 1, extraType: 'WIDE', isWicket: false } },
  { label: 'NB', payload: { runsOffBat: 0, extraRuns: 1, extraType: 'NO_BALL', isWicket: false } },
];

export function AdminSimulatePanel({ matchId }: { matchId: string }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lastTriggered, setLastTriggered] = useState<string | null>(null);

  const trigger = async (label: string, payload?: SimulateDeliveryRequest) => {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const res = await simulateDelivery(matchId, payload);
      setLastTriggered(`Triggered ${label} → seq #${res.seq}`);
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        setError(message || 'Simulation failed.');
      } else {
        setError('Simulation failed.');
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <section
      className="rounded-2xl border border-amber-500/30 bg-amber-950/20 p-4"
      aria-label="Admin match simulator controls"
    >
      <div className="mb-2 flex items-center justify-between gap-2">
        <h2 className="text-xs font-bold uppercase tracking-wider text-amber-300">
          Admin Simulator Controls
        </h2>
        {lastTriggered && <span className="text-[11px] text-emerald-300">{lastTriggered}</span>}
      </div>
      <div className="flex flex-wrap gap-2">
        {PRESETS.map((p) => (
          <button
            key={p.label}
            type="button"
            disabled={busy}
            onClick={() => void trigger(p.label, p.payload)}
            className="rounded-lg border border-amber-400/40 bg-amber-500/10 px-3 py-1.5 text-xs font-semibold text-amber-100 hover:bg-amber-500/20 disabled:opacity-50"
          >
            + {p.label}
          </button>
        ))}
      </div>
      {error && <div className="mt-2"><ErrorBanner message={error} /></div>}
    </section>
  );
}
