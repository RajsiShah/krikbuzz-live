import type { BallPayload } from '../../types/ws';
import { getBallBadgeClasses, getBallBadgeLabel } from '../../utils/ballDisplay';

interface BallItemProps {
  ball: BallPayload;
  commentary?: string;
}

export function BallItem({ ball, commentary }: BallItemProps) {
  return (
    <article className="flex gap-3 rounded-xl border border-slate-800/80 bg-slate-950/50 p-3.5 transition hover:border-slate-700">
      <div className="flex shrink-0 flex-col items-center gap-1 pt-0.5">
        <span
          className={`inline-flex h-8 min-w-[2.25rem] items-center justify-center rounded-full border px-2 text-xs font-bold tabular-nums ${getBallBadgeClasses(ball)}`}
        >
          {getBallBadgeLabel(ball)}
        </span>
        <span className="text-[10px] font-medium tabular-nums text-slate-500">
          {ball.over}.{ball.ballInOver}
        </span>
      </div>

      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
          <p className="font-semibold text-slate-200">
            {ball.bowler} <span className="font-normal text-slate-500">to</span> {ball.batsman}
          </p>
          <span className="text-[10px] tabular-nums text-slate-500">#{ball.seq}</span>
        </div>

        {commentary ? (
          <p className="mt-1 text-sm leading-relaxed text-slate-300">{commentary}</p>
        ) : (
          <p className="mt-1 text-xs italic text-slate-500">
            {ball.isWicket
              ? `Wicket! (${ball.wicketType ?? 'OUT'})`
              : ball.extraType !== 'NONE'
                ? `${ball.extraType.replace('_', ' ')} — ${ball.runsOffBat + ball.extraRuns} run(s)`
                : `${ball.runsOffBat} run(s)`}
          </p>
        )}
      </div>
    </article>
  );
}
