package com.krikbuzz.security;

import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void generatesAndValidatesTokenClaims() {
        JwtService jwtService = new JwtService(VALID_SECRET, 60_000L);
        User user = createUser(UserRole.FAN);

        String token = jwtService.generateToken(user);
        UserPrincipal principal = jwtService.parseAndValidate(token).orElseThrow();

        assertThat(principal.id()).isEqualTo(user.getId());
        assertThat(principal.email()).isEqualTo(user.getEmail());
        assertThat(principal.name()).isEqualTo(user.getName());
        assertThat(principal.role()).isEqualTo(UserRole.FAN);
    }

    @Test
    void rejectsTamperedToken() {
        JwtService serviceA = new JwtService(VALID_SECRET, 60_000L);
        JwtService serviceB = new JwtService("fedcba9876543210fedcba9876543210fedcba9876543210", 60_000L);

        String token = serviceA.generateToken(createUser(UserRole.ADMIN));

        assertThat(serviceB.parseAndValidate(token)).isEmpty();
        assertThat(serviceA.parseAndValidate(token + "x")).isEmpty();
        assertThat(serviceA.parseAndValidate("not-a-jwt")).isEmpty();
    }

    @Test
    void rejectsExpiredToken() throws InterruptedException {
        JwtService jwtService = new JwtService(VALID_SECRET, 10L);
        String token = jwtService.generateToken(createUser(UserRole.FAN));
        Thread.sleep(30L);

        assertThat(jwtService.parseAndValidate(token)).isEmpty();
    }

    @Test
    void failsFastOnShortSecret() {
        assertThatThrownBy(() -> new JwtService("too-short", 60_000L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private User createUser(UserRole role) {
        User u = new User("test@example.com", "hashed", "Test User", role);
        u.setId(UUID.randomUUID());
        return u;
    }
}
