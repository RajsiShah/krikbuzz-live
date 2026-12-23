import { apiClient } from './apiClient';
import type {
  BallsResponse,
  InningsSummariesResponse,
  MatchesResponse,
  SimulateDeliveryRequest,
  SimulateDeliveryResponse,
} from '../types/match';

export async function getMatches(): Promise<MatchesResponse> {
  const { data } = await apiClient.get<MatchesResponse>('/api/matches');
  return data;
}

export async function getBallsSince(matchId: string, since = 0): Promise<BallsResponse> {
  const { data } = await apiClient.get<BallsResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/balls`,
    { params: { since } }
  );
  return data;
}

export async function getInningsSummaries(
  matchId: string,
  cycle?: number
): Promise<InningsSummariesResponse> {
  const { data } = await apiClient.get<InningsSummariesResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/summaries`,
    { params: cycle !== undefined ? { cycle } : undefined }
  );
  return data;
}

export async function simulateDelivery(
  matchId: string,
  payload?: SimulateDeliveryRequest
): Promise<SimulateDeliveryResponse> {
  const { data } = await apiClient.post<SimulateDeliveryResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/simulate`,
    payload ?? {}
  );
  return data;
}
