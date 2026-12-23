import type { BallPayload, ScoreboardPayload } from './ws';

export interface MatchDto {
  id: string;
  title: string;
  teamA: string;
  teamB: string;
  status: 'LIVE' | 'INNINGS_BREAK' | 'COMPLETED' | string;
  totalOversLimit: number;
  currentCycle: number;
  currentInnings: number;
  targetRuns: number | null;
  lastSeq: number;
  scoreboard: ScoreboardPayload;
}

export interface MatchesResponse {
  matches: MatchDto[];
}

export interface BallsResponse {
  balls: BallPayload[];
}

export interface SimulateDeliveryRequest {
  runsOffBat?: number;
  extraRuns?: number;
  extraType?: 'NONE' | 'WIDE' | 'NO_BALL' | 'BYE' | 'LEG_BYE';
  isWicket?: boolean;
  wicketType?: 'CAUGHT' | 'BOWLED' | 'LBW' | 'RUN_OUT' | 'STUMPED';
  batsman?: string;
  bowler?: string;
}

export interface SimulateDeliveryResponse {
  type: 'ball';
  seq: number;
  matchId: string;
  ball: BallPayload;
  scoreboard: ScoreboardPayload;
}

export interface InningsSummaryDto {
  id: string;
  matchId: string;
  cycleNumber: number;
  innings: number;
  highlights: string[];
  provider: string;
  createdAt: string;
}

export interface InningsSummariesResponse {
  matchId: string;
  summaries: InningsSummaryDto[];
}
