package com.krikbuzz.dto;

public record AuthResponse(
        String token,
        UserDto user
) {
}
