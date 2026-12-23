import { AI_REQUEST_TIMEOUT_MS, apiClient } from './apiClient';
import type { AskMatchRequest, AskMatchResponse } from '../types/ask';

export async function askMatch(
  matchId: string,
  payload: AskMatchRequest
): Promise<AskMatchResponse> {
  const { data } = await apiClient.post<AskMatchResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/ask`,
    payload,
    { timeout: AI_REQUEST_TIMEOUT_MS }
  );
  return data;
}
