import type { ChatMessageDto } from '../types/chat';

function parseTimestamp(value: string): number {
  const ms = Date.parse(value);
  return Number.isNaN(ms) ? 0 : ms;
}

/**
 * Merges existing and incoming chat messages into a deduplicated,
 * chronologically ordered list keyed by `message.id`.
 */
export function mergeChatMessages(
  existing: ChatMessageDto[],
  incoming: ChatMessageDto[]
): ChatMessageDto[] {
  if (incoming.length === 0) {
    return existing;
  }

  const byId = new Map<string, ChatMessageDto>();
  for (const msg of existing) {
    byId.set(msg.id, msg);
  }
  for (const msg of incoming) {
    byId.set(msg.id, msg);
  }

  return Array.from(byId.values()).sort((a, b) => {
    const timeDiff = parseTimestamp(a.createdAt) - parseTimestamp(b.createdAt);
    if (timeDiff !== 0) {
      return timeDiff;
    }
    return a.id.localeCompare(b.id);
  });
}
