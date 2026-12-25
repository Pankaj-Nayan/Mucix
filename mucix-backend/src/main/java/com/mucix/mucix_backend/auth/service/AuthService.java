package com.mucix.mucix_backend.auth.service;

import com.mucix.mucix_backend.auth.dto.AuthResponse;
import com.mucix.mucix_backend.auth.dto.AuthUserResponse;
import com.mucix.mucix_backend.auth.dto.ChangePasswordRequest;
import com.mucix.mucix_backend.auth.dto.LoginRequest;
import com.mucix.mucix_backend.auth.dto.RegisterRequest;
import com.mucix.mucix_backend.auth.dto.UpdateProfileRequest;
import com.mucix.mucix_backend.auth.entity.RevokedToken;
import com.mucix.mucix_backend.auth.entity.User;
import com.mucix.mucix_backend.auth.repository.RevokedTokenRepository;
import com.mucix.mucix_backend.auth.repository.UserRepository;
import com.mucix.mucix_backend.common.exception.ConflictException;
import com.mucix.mucix_backend.common.exception.InvalidCredentialsException;
import com.mucix.mucix_backend.common.exception.ResourceNotFoundException;
import com.mucix.mucix_backend.common.security.CurrentUserService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Service
public class AuthService {

    private static final String INVALID_LOGIN = "Invalid email or password";

    private final UserRepository userRepository;
    private final RevokedTokenRepository revokedTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final CurrentUserService currentUserService;

    public AuthService(UserRepository userRepository, RevokedTokenRepository revokedTokenRepository,
                       PasswordEncoder passwordEncoder, JwtTokenService jwtTokenService,
                       CurrentUserService currentUserService) {
        this.userRepository = userRepository;
        this.revokedTokenRepository = revokedTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normaliseEmail(request.getEmail());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        User user = new User();
        user.setDisplayName(request.getDisplayName().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Concurrent registration with the same email hit the unique constraint
            throw new ConflictException("An account with this email already exists");
        }
        return toAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(normaliseEmail(request.getEmail()))
                .orElseThrow(() -> new InvalidCredentialsException(INVALID_LOGIN));
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException(INVALID_LOGIN);
        }
        return toAuthResponse(user);
    }

    @Transactional
    public void logout() {
        Jwt jwt = currentUserService.getJwt();
        Instant expiresAt = jwt.getExpiresAt() != null ? jwt.getExpiresAt() : Instant.now();
        if (jwt.getId() != null && !revokedTokenRepository.existsById(jwt.getId())) {
            revokedTokenRepository.save(new RevokedToken(jwt.getId(), expiresAt));
        }
        revokedTokenRepository.deleteExpired(Instant.now());
    }

    @Transactional(readOnly = true)
    public AuthUserResponse getCurrentUser() {
        return AuthUserResponse.from(loadCurrentUser());
    }

    @Transactional
    public AuthUserResponse updateProfile(UpdateProfileRequest request) {
        User user = loadCurrentUser();
        user.setDisplayName(request.getDisplayName().trim());
        return AuthUserResponse.from(userRepository.save(user));
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        User user = loadCurrentUser();
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
    }

    private User loadCurrentUser() {
        Long userId = currentUserService.getUserId();
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
    }

    private AuthResponse toAuthResponse(User user) {
        JwtTokenService.IssuedToken token = jwtTokenService.issue(user);
        return new AuthResponse(token.value(), token.expiresAt(), AuthUserResponse.from(user));
    }

    private static String normaliseEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
