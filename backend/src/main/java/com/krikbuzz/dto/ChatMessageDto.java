package com.krikbuzz.dto;

import com.krikbuzz.entity.ChatMessage;

import java.time.Instant;
import java.util.UUID;

/**
 * Public chat message DTO. Never exposes user email, password hash, or JWT fields.
 */
public record ChatMessageDto(
        UUID id,
        String matchId,
        UUID userId,
        String userName,
        String text,
        Instant createdAt
) {
    public static ChatMessageDto from(ChatMessage entity) {
        return new ChatMessageDto(
                entity.getId(),
                entity.getMatch().getId(),
                entity.getUser().getId(),
                entity.getUserName(),
                entity.getMessageText(),
                entity.getCreatedAt()
        );
    }
}
