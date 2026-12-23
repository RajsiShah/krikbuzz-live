import { useEffect, useState } from 'react';
import type { MatchDto } from '../../types/match';
import type { ScoreboardPayload } from '../../types/ws';
import { RecentBallsBar } from './RecentBallsBar';

interface LiveScoreboardProps {
  match: MatchDto;
  scoreboard: ScoreboardPayload;
}

export function LiveScoreboard({ match, scoreboard }: LiveScoreboardProps) {
  const [pulse, setPulse] = useState(false);

  useEffect(() => {
    setPulse(true);
    const id = window.setTimeout(() => setPulse(false), 450);
    return () => window.clearTimeout(id);
  }, [scoreboard.totalRuns, scoreboard.wickets, scoreboard.legalBalls]);

  const battingTeam = scoreboard.innings === 1 ? match.teamA : match.teamB;
  const bowlingTeam = scoreboard.innings === 1 ? match.teamB : match.teamA;

  const statusTone =
    scoreboard.status === 'LIVE'
      ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30'
      : scoreboard.status === 'INNINGS_BREAK'
        ? 'bg-amber-500/15 text-amber-200 border-amber-500/30'
        : 'bg-slate-700/50 text-slate-200 border-slate-600';

  return (
    <section
      className="rounded-2xl border border-slate-800 bg-gradient-to-br from-slate-900 via-slate-900 to-slate-950 p-5 shadow-xl sm:p-6"
      aria-label="Live scoreboard"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-xs font-medium uppercase tracking-wider text-slate-400">
            {match.teamA} vs {match.teamB} • T{match.totalOversLimit}
          </p>
          <h1 className="mt-1 text-lg font-bold text-slate-100 sm:text-xl">
            {battingTeam}{' '}
            <span className="text-sm font-normal text-slate-400">
              batting (Inn {scoreboard.innings})
            </span>
          </h1>
        </div>
        <span
          className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[11px] font-semibold tracking-wide ${statusTone}`}
        >
          {scoreboard.status.replace('_', ' ')}
        </span>
      </div>

      <div className="mt-5 flex flex-wrap items-end justify-between gap-4">
        <div
          className={`transition-transform duration-300 ${pulse ? 'scale-[1.03]' : 'scale-100'}`}
          aria-live="polite"
        >
          <p className="text-4xl font-extrabold tracking-tight tabular-nums text-white sm:text-5xl">
            {scoreboard.totalRuns}
            <span className="text-slate-500">/</span>
            {scoreboard.wickets}
          </p>
          <p className="mt-1 text-sm text-slate-400 tabular-nums">
            <span className="font-semibold text-slate-200">{scoreboard.overs}</span> overs
            <span className="mx-2 text-slate-600">•</span>
            Bowling: {bowlingTeam}
          </p>
        </div>

        <dl className="grid grid-cols-3 gap-3 text-center sm:gap-4">
          <div className="rounded-xl border border-slate-800 bg-slate-950/60 px-3 py-2">
            <dt className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              Run Rate
            </dt>
            <dd className="mt-0.5 text-base font-bold tabular-nums text-emerald-300">
              {scoreboard.runRate.toFixed(2)}
            </dd>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-950/60 px-3 py-2">
            <dt className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              Extras
            </dt>
            <dd className="mt-0.5 text-base font-bold tabular-nums text-slate-200">
              {scoreboard.extras}
            </dd>
          </div>
          <div className="rounded-xl border border-slate-800 bg-slate-950/60 px-3 py-2">
            <dt className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              {scoreboard.targetRuns != null ? 'Target' : 'Over'}
            </dt>
            <dd className="mt-0.5 text-base font-bold tabular-nums text-slate-200">
              {scoreboard.targetRuns != null ? scoreboard.targetRuns : scoreboard.currentOver}
            </dd>
          </div>
        </dl>
      </div>

      <div className="mt-5 border-t border-slate-800/80 pt-4">
        <p className="mb-2 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
          Recent Deliveries
        </p>
        <RecentBallsBar balls={scoreboard.recentBalls} />
      </div>
    </section>
  );
}
