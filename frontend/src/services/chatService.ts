import { AI_REQUEST_TIMEOUT_MS, apiClient } from './apiClient';
import type { ChatHistoryResponse, ChatMessageDto, SendChatRequest } from '../types/chat';

export async function getRecentChat(matchId: string, limit = 50): Promise<ChatHistoryResponse> {
  const { data } = await apiClient.get<ChatHistoryResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/chat`,
    { params: { limit } }
  );
  return data;
}

export async function sendChatMessage(
  matchId: string,
  payload: SendChatRequest
): Promise<ChatMessageDto> {
  const { data } = await apiClient.post<ChatMessageDto>(
    `/api/matches/${encodeURIComponent(matchId)}/chat`,
    payload,
    { timeout: AI_REQUEST_TIMEOUT_MS }
  );
  return data;
}
