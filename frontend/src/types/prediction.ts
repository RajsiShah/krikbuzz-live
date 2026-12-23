export type PredictionBucket = '0-5' | '6-10' | '11+';

export interface CreatePredictionRequest {
  innings: number;
  over: number;
  bucket: PredictionBucket;
}

export interface PredictionDto {
  id: string;
  matchId: string;
  cycleNumber: number;
  innings: number;
  over: number;
  bucket: PredictionBucket;
  actualRuns: number | null;
  pointsAwarded: number | null;
  scored: boolean;
  createdAt: string;
  scoredAt: string | null;
}

export interface PredictionsResponse {
  predictions: PredictionDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface LeaderboardEntryDto {
  rank: number;
  userId: string;
  name: string;
  totalPoints: number;
  predictionsScored: number;
  exactHits: number;
  adjacentHits: number;
  accuracyPct: number;
}

export interface LeaderboardResponse {
  matchId?: string | null;
  leaderboard: LeaderboardEntryDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
