package com.krikbuzz.security;

import com.krikbuzz.entity.UserRole;

import java.util.UUID;

public record UserPrincipal(
        UUID id,
        String email,
        String name,
        UserRole role
) {
}
