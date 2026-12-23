import type { BallPayload } from '../types/ws';

export function getBallBadgeLabel(ball: BallPayload): string {
  if (ball.isWicket) return 'W';
  switch (ball.extraType) {
    case 'WIDE':
      return ball.extraRuns > 1 ? `${ball.extraRuns}WD` : 'WD';
    case 'NO_BALL':
      return ball.runsOffBat > 0 ? `${ball.runsOffBat}+NB` : 'NB';
    case 'BYE':
      return `${ball.extraRuns}B`;
    case 'LEG_BYE':
      return `${ball.extraRuns}LB`;
    default:
      return String(ball.runsOffBat);
  }
}

export function getBallBadgeClasses(ball: BallPayload): string {
  if (ball.isWicket) {
    return 'bg-rose-500/20 text-rose-300 border-rose-500/40';
  }
  if (ball.runsOffBat === 6) {
    return 'bg-purple-500/20 text-purple-200 border-purple-400/40';
  }
  if (ball.runsOffBat === 4) {
    return 'bg-sky-500/20 text-sky-200 border-sky-400/40';
  }
  if (ball.extraType === 'WIDE' || ball.extraType === 'NO_BALL') {
    return 'bg-amber-500/20 text-amber-200 border-amber-400/40';
  }
  if (ball.runsOffBat === 0 && ball.extraRuns === 0) {
    return 'bg-slate-800 text-slate-400 border-slate-700';
  }
  return 'bg-emerald-500/15 text-emerald-200 border-emerald-500/30';
}
