import type { BallPayload } from '../../types/ws';
import { EmptyState } from '../ui/StateViews';
import { BallItem } from './BallItem';

interface BallFeedProps {
  balls: BallPayload[];
  commentaryByBallId: Record<string, string>;
}

export function BallFeed({ balls, commentaryByBallId }: BallFeedProps) {
  const ordered = [...balls].sort((a, b) => b.seq - a.seq).slice(0, 60);

  return (
    <section
      className="rounded-2xl border border-slate-800 bg-slate-900 p-4 sm:p-5"
      aria-label="Ball-by-ball commentary feed"
    >
      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 className="text-sm font-bold uppercase tracking-wider text-slate-200">
          Ball-by-Ball Commentary
        </h2>
        <span className="text-xs text-slate-500">{balls.length} balls</span>
      </div>

      {ordered.length === 0 ? (
        <EmptyState
          title="No deliveries yet"
          description="Live balls and AI commentary will appear here automatically."
        />
      ) : (
        <div className="max-h-[560px] space-y-2.5 overflow-y-auto pr-1">
          {ordered.map((ball) => (
            <BallItem
              key={ball.id}
              ball={ball}
              commentary={commentaryByBallId[ball.id]}
            />
          ))}
        </div>
      )}
    </section>
  );
}
