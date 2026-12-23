package com.krikbuzz.service;

import com.krikbuzz.dto.AuthResponse;
import com.krikbuzz.dto.LoginRequest;
import com.krikbuzz.dto.SignupRequest;
import com.krikbuzz.dto.UserDto;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.exception.ConflictException;
import com.krikbuzz.exception.UnauthorizedException;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS_MSG = "Invalid email or password.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse signup(SignupRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists.");
        }

        // Always hardcode FAN on public signup — never accept role from client input.
        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.name().trim(),
                UserRole.FAN
        );

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("An account with this email already exists.");
        }

        String token = jwtService.generateToken(user);
        return new AuthResponse(token, UserDto.from(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS_MSG));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException(INVALID_CREDENTIALS_MSG);
        }

        String token = jwtService.generateToken(user);
        return new AuthResponse(token, UserDto.from(user));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
