import type { ChatMessageDto } from './chat';

export interface BallPayload {
  id: string;
  matchId: string;
  seq: number;
  innings: number;
  over: number;
  ballInOver: number;
  batsman: string;
  bowler: string;
  runsOffBat: number;
  extraRuns: number;
  extraType: string;
  isWicket: boolean;
  wicketType: string | null;
  isLegal: boolean;
  timestamp: string;
}

export interface ScoreboardPayload {
  innings: number;
  totalRuns: number;
  wickets: number;
  extras: number;
  legalBalls: number;
  overs: string;
  runRate: number;
  currentOver: number;
  targetRuns: number | null;
  status: string;
  recentBalls: BallPayload[];
}

export interface BallWsEvent {
  type: 'ball';
  seq: number;
  matchId: string;
  ball: BallPayload;
  scoreboard: ScoreboardPayload;
}

export interface SyncCompleteWsEvent {
  type: 'sync_complete';
  matchId: string;
  lastSeq: number;
}

export interface LeaderboardUpdatedWsEvent {
  type: 'leaderboard_updated';
  matchId: string;
  innings: number;
  completedOver: number;
}

export interface ChatWsEvent {
  type: 'chat';
  matchId: string;
  message: ChatMessageDto;
}

export interface CommentaryWsEvent {
  type: 'commentary';
  matchId: string;
  ballId: string;
  ballSeq: number;
  text: string;
}

export interface InningsSummaryWsEvent {
  type: 'innings_summary';
  matchId: string;
  cycleNumber: number;
  innings: number;
  highlights: string[];
  provider: string;
}

export type MatchWsEvent =
  | BallWsEvent
  | SyncCompleteWsEvent
  | LeaderboardUpdatedWsEvent
  | ChatWsEvent
  | CommentaryWsEvent
  | InningsSummaryWsEvent;

export type WsConnectionState =
  | 'connecting'
  | 'replaying'
  | 'live'
  | 'reconnecting'
  | 'disconnected';
