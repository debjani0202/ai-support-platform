package com.supportai.auth.service;

import com.supportai.auth.dto.ForgotPasswordRequest;
import com.supportai.auth.dto.ForgotPasswordResponse;
import com.supportai.auth.entity.PasswordResetToken;
import com.supportai.auth.repository.PasswordResetTokenRepository;
import com.supportai.auth.repository.RefreshTokenRepository;
import com.supportai.common.email.EmailService;
import com.supportai.rate.NanoTicker;
import com.supportai.rate.RateLimitRegistry;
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
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Dedicated unit tests for account-level rate limiting and abuse prevention in {@link PasswordResetService}.
 * Verifies that:
 * - 3 requests per 15-minute sliding window are permitted per account identifier.
 * - The 4th request within the window is throttled (suppressing token creation & email dispatch).
 * - Nonexistent accounts are throttled identically without exposing existence.
 * - Throttling one account does not affect different accounts.
 * - The 60-second database cooldown and 15-minute sliding-window throttle operate orthogonally.
 * - Throttled accounts recover cleanly after the 15-minute window expires.
 */
class PasswordResetServiceAccountThrottlingTest {

    private static final String GENERIC_RESPONSE_MESSAGE =
            "If an account exists with this email address, a password reset link has been sent.";

    private UserRepository userRepository;
    private PasswordResetTokenRepository tokenRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private PasswordEncoder passwordEncoder;
    private EmailService emailService;
    private EntityManager entityManager;

    private SettableNanoTicker fakeTicker;
    private RateLimitRegistry accountRegistry;
    private PasswordResetService passwordResetService;

    private User aliceUser;
    private User bobUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        tokenRepository = mock(PasswordResetTokenRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailService = mock(EmailService.class);
        entityManager = mock(EntityManager.class);

        // Deterministic test ticker initialized to 1 second
        fakeTicker = new SettableNanoTicker(1_000_000_000L);

        // Account registry with 15-minute default window
        long windowNanos = Duration.ofMinutes(15).toNanos();
        accountRegistry = new RateLimitRegistry(100, windowNanos, fakeTicker, null, null);

        passwordResetService = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                false,
                TransactionOperations.withoutTransaction(),
                accountRegistry
        );

        aliceUser = new User("Alice", "alice@example.com", "encoded-alice-pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(aliceUser, "id", 101L);

        bobUser = new User("Bob", "bob@example.com", "encoded-bob-pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(bobUser, "id", 102L);

        when(entityManager.getReference(eq(User.class), eq(101L))).thenReturn(aliceUser);
        when(entityManager.getReference(eq(User.class), eq(102L))).thenReturn(bobUser);
    }

    @Test
    @DisplayName("1. Three requests within window are permitted and dispatch reset emails")
    void forgotPassword_threeRequestsWithinWindow_allowsAllThreeAndDispatchesEmails() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(aliceUser));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.empty());

        ForgotPasswordRequest request = new ForgotPasswordRequest("alice@example.com");

        // Execute 3 requests within the 15-minute window
        for (int i = 1; i <= 3; i++) {
            fakeTicker.advance(Duration.ofSeconds(10));
            ForgotPasswordResponse response = passwordResetService.forgotPassword(request);

            assertNotNull(response, "Response must not be null for attempt " + i);
            assertEquals(GENERIC_RESPONSE_MESSAGE, response.message());
        }

        // Verify token saved and email sent for all 3 attempts
        verify(tokenRepository, times(3)).save(any(PasswordResetToken.class));
        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());
    }

    @Test
    @DisplayName("2. Fourth request within window is throttled: suppresses token generation & email dispatch while returning generic 200")
    void forgotPassword_fourthRequestWithinWindow_suppressesTokenAndEmail_returnsGeneric200() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(aliceUser));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.empty());

        ForgotPasswordRequest request = new ForgotPasswordRequest("alice@example.com");

        // 3 successful requests
        for (int i = 1; i <= 3; i++) {
            fakeTicker.advance(Duration.ofSeconds(10));
            passwordResetService.forgotPassword(request);
        }

        verify(tokenRepository, times(3)).save(any(PasswordResetToken.class));
        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());
        verify(userRepository, times(3)).findByEmail("alice@example.com");

        // 4th request within 15 minutes (advance by 10 seconds, total elapsed = 40s << 15m)
        fakeTicker.advance(Duration.ofSeconds(10));
        ForgotPasswordResponse response4 = passwordResetService.forgotPassword(request);

        assertNotNull(response4);
        assertEquals(GENERIC_RESPONSE_MESSAGE, response4.message(),
                "4th response must return identical generic 200 message to avoid user enumeration");

        // Verify that token creation and email dispatch were NOT invoked for the 4th request
        verify(tokenRepository, times(3)).save(any(PasswordResetToken.class));
        verify(emailService, times(3)).sendPasswordResetEmail(anyString(), anyString());

        // Verify pre-lookup short-circuit: userRepository was not even queried for the throttled 4th request
        verify(userRepository, times(3)).findByEmail("alice@example.com");
    }

    @Test
    @DisplayName("3. Nonexistent account requests are throttled at 4th attempt and preserve generic response without leaking existence")
    void forgotPassword_nonexistentAccount_throttlesAtFourthAttempt_preservesGeneric200() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        ForgotPasswordRequest ghostRequest = new ForgotPasswordRequest("ghost@example.com");

        // 3 requests for nonexistent account
        for (int i = 1; i <= 3; i++) {
            fakeTicker.advance(Duration.ofSeconds(10));
            ForgotPasswordResponse response = passwordResetService.forgotPassword(ghostRequest);

            assertNotNull(response);
            assertEquals(GENERIC_RESPONSE_MESSAGE, response.message());
        }

        // userRepository was queried 3 times to check for account existence
        verify(userRepository, times(3)).findByEmail("ghost@example.com");
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
        verify(tokenRepository, never()).save(any(PasswordResetToken.class));

        // 4th request for nonexistent account
        fakeTicker.advance(Duration.ofSeconds(10));
        ForgotPasswordResponse response4 = passwordResetService.forgotPassword(ghostRequest);

        assertNotNull(response4);
        assertEquals(GENERIC_RESPONSE_MESSAGE, response4.message(),
                "Nonexistent account must return identical generic message when throttled");

        // Throttled before DB lookup: userRepository query count must remain 3
        verify(userRepository, times(3)).findByEmail("ghost@example.com");
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
        verify(tokenRepository, never()).save(any(PasswordResetToken.class));
    }

    @Test
    @DisplayName("4. Throttling one account does not affect a different account")
    void forgotPassword_throttlingOneAccount_doesNotAffectDifferentAccount() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(aliceUser));
        when(userRepository.findByEmail("bob@example.com")).thenReturn(Optional.of(bobUser));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(anyLong())).thenReturn(Optional.empty());

        ForgotPasswordRequest aliceRequest = new ForgotPasswordRequest("alice@example.com");
        ForgotPasswordRequest bobRequest = new ForgotPasswordRequest("bob@example.com");

        // Exhaust Alice's 3 requests
        for (int i = 1; i <= 3; i++) {
            fakeTicker.advance(Duration.ofSeconds(5));
            passwordResetService.forgotPassword(aliceRequest);
        }

        // Alice's 4th request is throttled
        fakeTicker.advance(Duration.ofSeconds(5));
        passwordResetService.forgotPassword(aliceRequest);
        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // Bob requests password reset: must succeed independently
        fakeTicker.advance(Duration.ofSeconds(5));
        ForgotPasswordResponse bobResponse = passwordResetService.forgotPassword(bobRequest);

        assertNotNull(bobResponse);
        assertEquals(GENERIC_RESPONSE_MESSAGE, bobResponse.message());

        // Verify Bob's reset email was dispatched
        verify(emailService, times(1)).sendPasswordResetEmail(eq("bob@example.com"), anyString());
        verify(tokenRepository, times(4)).save(any(PasswordResetToken.class)); // 3 for Alice + 1 for Bob
    }

    @Test
    @DisplayName("5. 60-second database cooldown and 15-minute sliding-window throttle operate orthogonally")
    void forgotPassword_sixtySecondCooldownAndFifteenMinuteThrottle_operateOrthogonally() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(aliceUser));

        ForgotPasswordRequest request = new ForgotPasswordRequest("alice@example.com");

        // Attempt 1 at t = 0s: No previous token -> succeeds
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.empty());
        ForgotPasswordResponse resp1 = passwordResetService.forgotPassword(request);
        assertEquals(GENERIC_RESPONSE_MESSAGE, resp1.message());
        verify(emailService, times(1)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // Attempt 2 at t = 15s (within 60-second cooldown):
        // Account throttle allows (count = 1 < 3), but DB cooldown suppresses token & email
        fakeTicker.advance(Duration.ofSeconds(15));
        PasswordResetToken recentToken = mock(PasswordResetToken.class);
        when(recentToken.getCreatedAt()).thenReturn(Instant.now().minusSeconds(15));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.of(recentToken));

        ForgotPasswordResponse resp2 = passwordResetService.forgotPassword(request);
        assertEquals(GENERIC_RESPONSE_MESSAGE, resp2.message());
        // Email count remains 1 due to 60s cooldown suppression
        verify(emailService, times(1)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // Attempt 3 at t = 80s:
        // Cooldown expired (80s - 15s = 65s > 60s), and account throttle allows (count = 2 < 3) -> succeeds
        fakeTicker.advance(Duration.ofSeconds(65));
        PasswordResetToken oldToken = mock(PasswordResetToken.class);
        when(oldToken.getCreatedAt()).thenReturn(Instant.now().minusSeconds(65));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.of(oldToken));

        ForgotPasswordResponse resp3 = passwordResetService.forgotPassword(request);
        assertEquals(GENERIC_RESPONSE_MESSAGE, resp3.message());
        // Second email dispatched
        verify(emailService, times(2)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // Attempt 4 at t = 90s:
        // Cooldown would have expired (mocked as old), BUT account-level 15m throttle triggers (count = 3 >= 3)
        fakeTicker.advance(Duration.ofSeconds(10));
        ForgotPasswordResponse resp4 = passwordResetService.forgotPassword(request);
        assertEquals(GENERIC_RESPONSE_MESSAGE, resp4.message());
        // Email count remains 2 (throttled by 15-minute account limit)
        verify(emailService, times(2)).sendPasswordResetEmail(eq("alice@example.com"), anyString());
    }

    @Test
    @DisplayName("6. After 15-minute sliding window expires, previously throttled account recovers cleanly")
    void forgotPassword_afterWindowExpires_throttledAccountRecovers() {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(aliceUser));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(101L)).thenReturn(Optional.empty());

        ForgotPasswordRequest request = new ForgotPasswordRequest("alice@example.com");

        // 3 requests within 1 minute
        for (int i = 1; i <= 3; i++) {
            fakeTicker.advance(Duration.ofSeconds(20));
            passwordResetService.forgotPassword(request);
        }
        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // 4th request at t = 1m10s: throttled
        fakeTicker.advance(Duration.ofSeconds(10));
        passwordResetService.forgotPassword(request);
        verify(emailService, times(3)).sendPasswordResetEmail(eq("alice@example.com"), anyString());

        // Advance ticker beyond the 15-minute window from the first request
        // (15 minutes + 1 second)
        fakeTicker.advance(Duration.ofMinutes(15).plusSeconds(1));

        // 5th request: window has slid past the oldest request -> permitted!
        ForgotPasswordResponse resp5 = passwordResetService.forgotPassword(request);
        assertNotNull(resp5);
        assertEquals(GENERIC_RESPONSE_MESSAGE, resp5.message());

        // Verify that 4th email was successfully dispatched after recovery
        verify(emailService, times(4)).sendPasswordResetEmail(eq("alice@example.com"), anyString());
        verify(tokenRepository, times(4)).save(any(PasswordResetToken.class));
    }

    /**
     * Deterministic, thread-safe monotonic nanosecond ticker for rate-limiting tests.
     */
    private static class SettableNanoTicker implements NanoTicker {
        private final AtomicLong currentNanos;

        SettableNanoTicker(long initialNanos) {
            this.currentNanos = new AtomicLong(initialNanos);
        }

        @Override
        public long read() {
            return currentNanos.get();
        }

        void advance(Duration duration) {
            currentNanos.addAndGet(duration.toNanos());
        }
    }
}
