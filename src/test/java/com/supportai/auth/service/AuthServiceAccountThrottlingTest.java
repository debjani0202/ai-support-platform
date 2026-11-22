package com.supportai.auth.service;

import com.supportai.auth.dto.ForgotPasswordRequest;
import com.supportai.auth.dto.ForgotPasswordResponse;
import com.supportai.auth.dto.LoginRequest;
import com.supportai.auth.entity.PasswordResetToken;
import com.supportai.auth.repository.PasswordResetTokenRepository;
import com.supportai.auth.repository.RefreshTokenRepository;
import com.supportai.common.email.EmailService;
import com.supportai.exception.RateLimitExceededException;
import com.supportai.rate.NanoTicker;
import com.supportai.rate.RateLimitRegistry;
import com.supportai.security.jwt.JwtService;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AuthServiceAccountThrottlingTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private RefreshTokenService refreshTokenService;
    private RefreshTokenRepository refreshTokenRepository;
    private EntityManager entityManager;
    private RateLimitRegistry accountRegistry;

    private AuthService authService;
    private User testUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        jwtService = mock(JwtService.class);
        refreshTokenService = mock(RefreshTokenService.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        entityManager = mock(EntityManager.class);

        // Registry with 15-minute window
        long windowNanos = Duration.ofMinutes(15).toNanos();
        accountRegistry = new RateLimitRegistry(100, windowNanos, NanoTicker.SYSTEM, null, null);

        // Dummy hash mock return
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$dummyHashStringForTimingParity1234567890");

        authService = new AuthService(
                userRepository,
                passwordEncoder,
                jwtService,
                refreshTokenService,
                refreshTokenRepository,
                entityManager,
                accountRegistry
        );

        testUser = new User("Alice", "alice@example.com", "encoded-real-password", Role.CUSTOMER);
        ReflectionTestUtils.setField(testUser, "id", 100L);
    }

    @Test
    @DisplayName("5 failed login attempts throttle account on 6th attempt with RateLimitExceededException")
    void testExistingUserAccountThrottling() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(testUser));
        when(passwordEncoder.matches("wrong-password", "encoded-real-password")).thenReturn(false);

        LoginRequest failedRequest = new LoginRequest("alice@example.com", "wrong-password");

        // 5 consecutive failed attempts
        for (int i = 1; i <= 5; i++) {
            assertThrows(IllegalArgumentException.class, () -> authService.login(failedRequest),
                    "Attempt " + i + " must throw bad credentials exception");
        }

        // 6th attempt must be throttled with RateLimitExceededException
        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class,
                () -> authService.login(failedRequest),
                "6th attempt must trigger account-level rate limiting");

        assertTrue(ex.getRetryAfterSeconds() > 0);
        assertTrue(ex.getMessage().contains("Too many failed login attempts"));
    }

    @Test
    @DisplayName("Nonexistent user login attempts execute dummy hash and throttle account after 5 failures")
    void testNonexistentUserAccountThrottlingAndTimingParity() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(eq("any-password"), anyString())).thenReturn(false);

        LoginRequest ghostRequest = new LoginRequest("ghost@example.com", "any-password");

        // 5 failed attempts on nonexistent user
        for (int i = 1; i <= 5; i++) {
            assertThrows(IllegalArgumentException.class, () -> authService.login(ghostRequest));
        }

        // Verify that passwordEncoder.matches was called 5 times against the dummy hash to equalize timing
        verify(passwordEncoder, times(5)).matches(eq("any-password"), eq("$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy"));

        // 6th attempt triggers RateLimitExceededException even though user does not exist in DB
        RateLimitExceededException ex = assertThrows(RateLimitExceededException.class,
                () -> authService.login(ghostRequest));

        assertTrue(ex.getMessage().contains("Too many failed login attempts"));
    }

    @Test
    @DisplayName("Successful authentication resets the failed login attempt counter")
    void testSuccessfulLoginResetsCounter() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(testUser));
        when(passwordEncoder.matches("wrong-password", "encoded-real-password")).thenReturn(false);
        when(passwordEncoder.matches("correct-password", "encoded-real-password")).thenReturn(true);

        // 4 failed attempts
        LoginRequest wrongRequest = new LoginRequest("alice@example.com", "wrong-password");
        for (int i = 1; i <= 4; i++) {
            assertThrows(IllegalArgumentException.class, () -> authService.login(wrongRequest));
        }

        // 5th attempt: successful login
        LoginRequest correctRequest = new LoginRequest("alice@example.com", "correct-password");
        authService.login(correctRequest);

        // Failure counter was reset. A subsequent failure should NOT be blocked by 429
        assertThrows(IllegalArgumentException.class, () -> authService.login(wrongRequest));
    }

    @Test
    @DisplayName("PasswordResetService enforces 3 requests per 15 minutes while preserving generic response")
    void testPasswordResetServiceAccountThrottlingDirectly() {
        PasswordResetTokenRepository tokenRepo = mock(PasswordResetTokenRepository.class);
        EmailService emailService = mock(EmailService.class);

        PasswordResetService resetService = new PasswordResetService(
                userRepository,
                tokenRepo,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                false,
                TransactionOperations.withoutTransaction(),
                accountRegistry
        );

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(testUser));
        when(tokenRepo.findFirstByUserIdOrderByCreatedAtDesc(100L)).thenReturn(Optional.empty());

        ForgotPasswordRequest request = new ForgotPasswordRequest("alice@example.com");

        // 3 requests allowed within 15 minutes
        for (int i = 1; i <= 3; i++) {
            ForgotPasswordResponse response = resetService.forgotPassword(request);
            assertEquals("If an account exists with this email address, a password reset link has been sent.",
                    response.message());
        }

        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // 4th request exceeds account limit of 3
        ForgotPasswordResponse response4 = resetService.forgotPassword(request);
        // Preserves identical generic message (no enumeration)
        assertEquals("If an account exists with this email address, a password reset link has been sent.",
                response4.message());

        // Token generation and email dispatch was suppressed on the 4th request
        verify(emailService, times(3)).sendPasswordResetEmail(anyString(), anyString());
    }
}
