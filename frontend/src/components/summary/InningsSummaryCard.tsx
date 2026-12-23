import type { InningsSummaryDto } from '../../types/match';

interface InningsSummaryCardProps {
  summaries: InningsSummaryDto[];
  loading?: boolean;
}

export function InningsSummaryCard({ summaries, loading = false }: InningsSummaryCardProps) {
  if (loading) {
    return (
      <section
        className="rounded-2xl border border-slate-800 bg-slate-900 p-4 sm:p-5"
        aria-label="Innings summary loading"
      >
        <p className="text-xs font-semibold uppercase tracking-wide text-slate-400">
          Loading innings summary...
        </p>
      </section>
    );
  }

  if (summaries.length === 0) {
    return null;
  }

  const latest = summaries[summaries.length - 1];
  const isFallback = latest.provider.toUpperCase() === 'FALLBACK';
  const highlights = latest.highlights.slice(0, 3);

  return (
    <section
      className="rounded-2xl border border-emerald-500/30 bg-gradient-to-br from-slate-900 to-slate-950 p-4 sm:p-5"
      aria-label="Innings summary"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-bold text-slate-100">
          Innings {latest.innings} Summary
          <span className="ml-2 text-xs font-normal text-slate-400">
            Cycle {latest.cycleNumber}
          </span>
        </h2>
        <span
          className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold uppercase tracking-wide ${
            isFallback
              ? 'border border-amber-500/40 bg-amber-500/10 text-amber-300'
              : 'border border-emerald-500/40 bg-emerald-500/10 text-emerald-300'
          }`}
        >
          {isFallback ? 'Stats Summary' : `AI • ${latest.provider}`}
        </span>
      </div>

      <ul className="mt-3 space-y-2 text-sm text-slate-200">
        {highlights.map((item, idx) => (
          <li key={`${latest.cycleNumber}-${latest.innings}-${idx}`} className="flex items-start gap-2.5">
            <span className="mt-1 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-500/15 text-[11px] font-bold text-emerald-300">
              {idx + 1}
            </span>
            <span className="leading-relaxed">{item}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
