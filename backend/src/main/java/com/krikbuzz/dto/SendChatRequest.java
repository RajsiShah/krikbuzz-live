package com.krikbuzz.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendChatRequest(
        @NotBlank(message = "Message text is required")
        @Size(max = 300, message = "Message text must not exceed 300 characters")
        String text
) {
}
