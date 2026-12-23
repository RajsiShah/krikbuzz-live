package com.krikbuzz.dto;

import java.util.List;

public record ChatHistoryResponse(
        String matchId,
        List<ChatMessageDto> messages
) {
}
