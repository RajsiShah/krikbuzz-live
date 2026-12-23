import type { InningsSummaryDto } from '../types/match';

function summaryKey(s: Pick<InningsSummaryDto, 'matchId' | 'cycleNumber' | 'innings'>): string {
  return `${s.matchId}:${s.cycleNumber}:${s.innings}`;
}

/**
 * Merges innings summaries, deduplicating by (matchId, cycleNumber, innings)
 * and ordering chronologically (cycleNumber ASC, innings ASC).
 */
export function mergeInningsSummaries(
  existing: InningsSummaryDto[],
  incoming: InningsSummaryDto[]
): InningsSummaryDto[] {
  if (incoming.length === 0) {
    return existing;
  }

  const byKey = new Map<string, InningsSummaryDto>();
  for (const s of existing) {
    byKey.set(summaryKey(s), s);
  }
  for (const s of incoming) {
    byKey.set(summaryKey(s), s);
  }

  return Array.from(byKey.values()).sort((a, b) => {
    if (a.cycleNumber !== b.cycleNumber) {
      return a.cycleNumber - b.cycleNumber;
    }
    return a.innings - b.innings;
  });
}
