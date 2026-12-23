import type { BallPayload } from '../../types/ws';
import { getBallBadgeClasses, getBallBadgeLabel } from '../../utils/ballDisplay';

export function RecentBallsBar({ balls }: { balls: BallPayload[] }) {
  const recent = balls.slice(-10);

  if (recent.length === 0) {
    return (
      <p className="text-xs text-slate-500">Waiting for the first delivery...</p>
    );
  }

  return (
    <div className="flex items-center gap-1.5 overflow-x-auto pb-1" aria-label="Recent deliveries">
      {recent.map((b) => (
        <span
          key={b.id}
          title={`Over ${b.over}.${b.ballInOver} — ${b.bowler} to ${b.batsman}`}
          className={`inline-flex h-8 min-w-[2rem] shrink-0 items-center justify-center rounded-full border px-2 text-xs font-bold tabular-nums ${getBallBadgeClasses(b)}`}
        >
          {getBallBadgeLabel(b)}
        </span>
      ))}
    </div>
  );
}
