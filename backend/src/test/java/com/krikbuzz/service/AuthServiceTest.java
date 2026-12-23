package com.krikbuzz.service;

import com.krikbuzz.dto.AuthResponse;
import com.krikbuzz.dto.LoginRequest;
import com.krikbuzz.dto.SignupRequest;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.exception.ConflictException;
import com.krikbuzz.exception.UnauthorizedException;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private JwtService jwtService;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void signupHashesPasswordAndForcesFanRole() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        when(jwtService.generateToken(any(User.class))).thenReturn("signed-jwt");

        AuthResponse response = authService.signup(new SignupRequest(" User@Example.com ", "secret123", "  Aarav  "));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();

        assertThat(saved.getEmail()).isEqualTo("user@example.com");
        assertThat(saved.getName()).isEqualTo("Aarav");
        assertThat(saved.getRole()).isEqualTo(UserRole.FAN);
        assertThat(saved.getPasswordHash()).isNotEqualTo("secret123");
        assertThat(passwordEncoder.matches("secret123", saved.getPasswordHash())).isTrue();
        assertThat(response.token()).isEqualTo("signed-jwt");
        assertThat(response.user().role()).isEqualTo("FAN");
    }

    @Test
    void signupRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.signup(new SignupRequest("dup@example.com", "secret123", "Dup")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void loginRejectsWrongPasswordWithGenericMessage() {
        User existing = new User("u@example.com", passwordEncoder.encode("correct"), "User", UserRole.FAN);
        when(userRepository.findByEmailIgnoreCase("u@example.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> authService.login(new LoginRequest("u@example.com", "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password.");
    }

    @Test
    void loginRejectsUnknownEmailWithSameGenericMessage() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@example.com", "any")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password.");
    }
}
