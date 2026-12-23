export interface ChatMessageDto {
  id: string;
  matchId: string;
  userId: string;
  userName: string;
  text: string;
  createdAt: string;
}

export interface ChatHistoryResponse {
  matchId: string;
  messages: ChatMessageDto[];
}

export interface SendChatRequest {
  text: string;
}
