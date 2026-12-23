import { apiClient } from './apiClient';
import type {
  CreatePredictionRequest,
  LeaderboardResponse,
  PredictionDto,
  PredictionsResponse,
} from '../types/prediction';

export async function submitPrediction(
  matchId: string,
  payload: CreatePredictionRequest
): Promise<PredictionDto> {
  const { data } = await apiClient.post<PredictionDto>(
    `/api/matches/${encodeURIComponent(matchId)}/predictions`,
    payload
  );
  return data;
}

export async function getMyMatchPredictions(
  matchId: string,
  page = 0,
  size = 20
): Promise<PredictionsResponse> {
  const { data } = await apiClient.get<PredictionsResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/predictions/me`,
    { params: { page, size } }
  );
  return data;
}

export async function getMyPredictions(
  matchId?: string,
  page = 0,
  size = 20
): Promise<PredictionsResponse> {
  const { data } = await apiClient.get<PredictionsResponse>('/api/predictions/me', {
    params: { ...(matchId ? { matchId } : {}), page, size },
  });
  return data;
}

export async function getMatchLeaderboard(
  matchId: string,
  page = 0,
  size = 20
): Promise<LeaderboardResponse> {
  const { data } = await apiClient.get<LeaderboardResponse>(
    `/api/matches/${encodeURIComponent(matchId)}/leaderboard`,
    { params: { page, size } }
  );
  return data;
}

export async function getGlobalLeaderboard(page = 0, size = 20): Promise<LeaderboardResponse> {
  const { data } = await apiClient.get<LeaderboardResponse>('/api/leaderboard', {
    params: { page, size },
  });
  return data;
}
