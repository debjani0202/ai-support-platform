package com.supportai.auth.service;

import com.supportai.auth.dto.ForgotPasswordRequest;
import com.supportai.auth.dto.ForgotPasswordResponse;
import com.supportai.auth.dto.ResetPasswordRequest;
import com.supportai.auth.dto.VerifyResetTokenResponse;
import com.supportai.auth.entity.PasswordResetToken;
import com.supportai.auth.repository.PasswordResetTokenRepository;
import com.supportai.auth.repository.RefreshTokenRepository;
import com.supportai.common.email.EmailDeliveryException;
import com.supportai.common.email.EmailService;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {

    private UserRepository userRepository;
    private PasswordResetTokenRepository tokenRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private PasswordEncoder passwordEncoder;
    private EmailService emailService;
    private EntityManager entityManager;
    private PasswordResetService passwordResetService;

    private User user;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        tokenRepository = mock(PasswordResetTokenRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailService = mock(EmailService.class);
        entityManager = mock(EntityManager.class);
        when(entityManager.getReference(eq(User.class), anyLong())).thenReturn(user);

        passwordResetService = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173"
        );

        user = new User(
                "John Doe",
                "john@example.com",
                "encoded-old-password",
                Role.CUSTOMER
        );
        ReflectionTestUtils.setField(user, "id", 1L);
    }

    @Test
    void forgotPassword_existingUser_generatesTokenAndSendsEmail() {
        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        ForgotPasswordResponse response = passwordResetService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );
        assertNull(response.devResetLink());

        InOrder inOrder = inOrder(refreshTokenRepository, tokenRepository, emailService);
        inOrder.verify(refreshTokenRepository).lockUserTokens(1L);
        inOrder.verify(tokenRepository).findFirstByUserIdOrderByCreatedAtDesc(1L);
        inOrder.verify(tokenRepository).invalidateActiveTokensForUser(eq(1L), any(Instant.class));
        inOrder.verify(tokenRepository).save(any(PasswordResetToken.class));
        inOrder.verify(emailService).sendPasswordResetEmail(eq("john@example.com"), contains("http://localhost:5173/reset-password?token="));
    }

    @Test
    void forgotPassword_devLinkEnabled_existingUser_returnsDevResetLink() {
        PasswordResetService devService = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                true
        );

        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        ForgotPasswordResponse response = devService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );
        assertNotNull(response.devResetLink());
        assertTrue(response.devResetLink().startsWith("http://localhost:5173/reset-password?token="));
        verify(emailService).sendPasswordResetEmail(eq("john@example.com"), eq(response.devResetLink()));
    }

    @Test
    void forgotPassword_devLinkEnabled_unknownUser_returnsNullDevResetLink() {
        PasswordResetService devService = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                true
        );

        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        ForgotPasswordResponse response = devService.forgotPassword(
                new ForgotPasswordRequest("unknown@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );
        assertNull(response.devResetLink());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    void forgotPassword_devLinkDisabled_existingUser_returnsNullDevResetLink() {
        PasswordResetService prodService = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                false
        );

        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        ForgotPasswordResponse response = prodService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );
        assertNull(response.devResetLink());
        verify(emailService).sendPasswordResetEmail(eq("john@example.com"), anyString());
    }

    @Test
    void forgotPassword_nonExistentUser_returnsGenericMessageWithoutSendingEmailOrLocking() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        ForgotPasswordResponse response = passwordResetService.forgotPassword(
                new ForgotPasswordRequest("unknown@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );

        verify(refreshTokenRepository, never()).lockUserTokens(anyLong());
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    void forgotPassword_cooldownActive_suppressesEmailAndTokenCreation() {
        PasswordResetToken recentToken = new PasswordResetToken(user, "hash", Instant.now().plus(10, ChronoUnit.MINUTES));
        ReflectionTestUtils.setField(recentToken, "createdAt", Instant.now().minus(20, ChronoUnit.SECONDS));

        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.of(recentToken));

        ForgotPasswordResponse response = passwordResetService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );

        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(tokenRepository, never()).invalidateActiveTokensForUser(anyLong(), any());
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    void verifyResetToken_validToken_returnsValidTrue() {
        String rawToken = "test-raw-token-123";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertTrue(response.valid());
        assertEquals("Token is valid", response.message());
    }

    @Test
    void verifyResetToken_nonExistentToken_returnsValidFalse() {
        String rawToken = "nonexistent-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertFalse(response.valid());
        assertEquals("Invalid or expired password reset token", response.message());
    }

    @Test
    void verifyResetToken_usedToken_returnsValidFalse() {
        String rawToken = "used-raw-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        token.setUsedAt(Instant.now().minus(1, ChronoUnit.MINUTES));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertFalse(response.valid());
        assertEquals("This password reset token has already been used", response.message());
    }

    @Test
    void verifyResetToken_expiredToken_returnsValidFalse() {
        String rawToken = "expired-raw-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().minus(5, ChronoUnit.MINUTES));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertFalse(response.valid());
        assertEquals("This password reset token has expired", response.message());
    }

    @Test
    void resetPassword_validToken_updatesPasswordMarksTokenUsedAndRevokesRefreshTokens() {
        String rawToken = "valid-reset-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));
        when(passwordEncoder.matches("NewPassword123", "encoded-old-password")).thenReturn(false);
        when(passwordEncoder.encode("NewPassword123")).thenReturn("encoded-new-password");

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");
        passwordResetService.resetPassword(request);

        assertEquals("encoded-new-password", user.getPassword());
        assertTrue(token.isUsed());
        assertNotNull(token.getUsedAt());

        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(entityManager).refresh(token);
        verify(entityManager).refresh(user);
        verify(userRepository).save(user);
        verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any(Instant.class));
        verify(tokenRepository).save(token);
        verify(entityManager, times(2)).flush();
    }

    @Test
    void resetPassword_acquiresUserAdvisoryLockBeforePessimisticTokenLookup() {
        String rawToken = "valid-reset-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));
        when(passwordEncoder.matches("NewPassword123", "encoded-old-password")).thenReturn(false);
        when(passwordEncoder.encode("NewPassword123")).thenReturn("encoded-new-password");

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");
        passwordResetService.resetPassword(request);

        InOrder inOrder = inOrder(tokenRepository, refreshTokenRepository, entityManager, userRepository);
        inOrder.verify(tokenRepository).findByTokenHash(tokenHash);
        inOrder.verify(refreshTokenRepository).lockUserTokens(1L);
        inOrder.verify(tokenRepository).findByTokenHashWithLock(tokenHash);
        inOrder.verify(entityManager).refresh(token);
        inOrder.verify(entityManager).refresh(user);
        inOrder.verify(userRepository).save(user);
        inOrder.verify(entityManager).flush();
        inOrder.verify(refreshTokenRepository).revokeAllByUserId(eq(1L), any(Instant.class));
        inOrder.verify(tokenRepository).save(token);
        inOrder.verify(entityManager).flush();
    }

    @Test
    void resetPassword_sameAsCurrentPassword_throwsIllegalArgumentExceptionWithoutRevokingTokens() {
        String rawToken = "valid-reset-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));
        when(passwordEncoder.matches("OldPassword123", "encoded-old-password")).thenReturn(true);

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "OldPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("New password must be different from current password", ex.getMessage());
        assertFalse(token.isUsed());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_usedToken_throwsIllegalArgumentExceptionWithoutRevokingTokens() {
        String rawToken = "used-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        token.setUsedAt(Instant.now().minus(2, ChronoUnit.MINUTES));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("This password reset token has already been used", ex.getMessage());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_tokenAlreadyUsedAfterLockAcquisition_throwsException() {
        String rawToken = "race-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));

        // Simulate another transaction marking the token as used while we waited for the advisory lock
        doAnswer(invocation -> {
            token.setUsedAt(Instant.now());
            return null;
        }).when(entityManager).refresh(token);

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("This password reset token has already been used", ex.getMessage());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_expiredToken_throwsIllegalArgumentExceptionWithoutRevokingTokens() {
        String rawToken = "expired-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().minus(5, ChronoUnit.MINUTES));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("This password reset token has expired", ex.getMessage());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_nonExistentToken_throwsIllegalArgumentExceptionWithoutLocking() {
        String rawToken = "missing-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("Invalid or expired password reset token", ex.getMessage());
        verify(refreshTokenRepository, never()).lockUserTokens(anyLong());
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_tokenUserMismatchAfterLock_throwsIllegalArgumentException() {
        String rawToken = "mismatch-token";
        String tokenHash = passwordResetService.hashToken(rawToken);

        User initialUser = new User("User 1", "user1@example.com", "pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(initialUser, "id", 1L);

        User competingUser = new User("User 2", "user2@example.com", "pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(competingUser, "id", 2L);

        PasswordResetToken initialToken = new PasswordResetToken(initialUser, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));
        PasswordResetToken lockedToken = new PasswordResetToken(competingUser, tokenHash, Instant.now().plus(10, ChronoUnit.MINUTES));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(initialToken));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(lockedToken));

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("Invalid or expired password reset token", ex.getMessage());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void resetPassword_blankOrNullToken_throwsIllegalArgumentExceptionImmediately() {
        assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(new ResetPasswordRequest(null, "NewPassword123"))
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(new ResetPasswordRequest("   ", "NewPassword123"))
        );

        verify(refreshTokenRepository, never()).lockUserTokens(anyLong());
        verify(tokenRepository, never()).findByTokenHash(anyString());
    }

    @Test
    void forgotPassword_generatesTokenWith10MinuteExpiry() {
        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        Instant before = Instant.now();
        passwordResetService.forgotPassword(new ForgotPasswordRequest("john@example.com"));
        Instant after = Instant.now();

        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());

        PasswordResetToken savedToken = tokenCaptor.getValue();
        assertNotNull(savedToken);
        assertNotNull(savedToken.getExpiresAt());

        // Token expiry must be 10 minutes into the future
        long minSeconds = ChronoUnit.SECONDS.between(before.plus(10, ChronoUnit.MINUTES), savedToken.getExpiresAt());
        long maxSeconds = ChronoUnit.SECONDS.between(after.plus(10, ChronoUnit.MINUTES), savedToken.getExpiresAt());
        assertTrue(Math.abs(minSeconds) <= 2, "ExpiresAt should be within 2 seconds of 10 minutes from call");
        assertTrue(Math.abs(maxSeconds) <= 2, "ExpiresAt should be within 2 seconds of 10 minutes from call");
    }

    @Test
    void verifyResetToken_tokenWithin10Minutes_isValid() {
        String rawToken = "active-within-10-minutes";
        String tokenHash = passwordResetService.hashToken(rawToken);

        // Created 5 minutes ago, expires in 5 minutes (within 10-minute validity)
        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().plus(5, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertTrue(response.valid());
        assertEquals("Token is valid", response.message());
    }

    @Test
    void verifyResetToken_tokenPast10Minutes_isExpired() {
        String rawToken = "expired-past-10-minutes";
        String tokenHash = passwordResetService.hashToken(rawToken);

        // Created 11 minutes ago with 10-minute validity (expired 1 minute ago)
        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().minus(1, ChronoUnit.MINUTES));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        VerifyResetTokenResponse response = passwordResetService.verifyResetToken(rawToken);

        assertFalse(response.valid());
        assertEquals("This password reset token has expired", response.message());
    }

    @Test
    void resetPassword_tokenPast10Minutes_throwsIllegalArgumentException() {
        String rawToken = "expired-token-attempt";
        String tokenHash = passwordResetService.hashToken(rawToken);

        PasswordResetToken token = new PasswordResetToken(user, tokenHash, Instant.now().minus(1, ChronoUnit.SECONDS));
        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(tokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));

        ResetPasswordRequest request = new ResetPasswordRequest(rawToken, "NewPassword123");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> passwordResetService.resetPassword(request)
        );

        assertEquals("This password reset token has expired", ex.getMessage());
        verify(refreshTokenRepository).lockUserTokens(1L);
        verify(userRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(anyLong(), any());
    }

    @Test
    void forgotPassword_emailDeliveryFails_returnsGenericSuccessResponseWithoutThrowing() {
        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());
        doThrow(new EmailDeliveryException("SMTP connection timed out"))
                .when(emailService)
                .sendPasswordResetEmail(anyString(), anyString());

        ForgotPasswordResponse response = passwordResetService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        assertEquals(
                "If an account exists with this email address, a password reset link has been sent.",
                response.message()
        );
        assertNull(response.devResetLink());
        verify(tokenRepository).save(any(PasswordResetToken.class));
    }

    @Test
    void forgotPassword_transactionCommitFails_emailNeverDispatched() {
        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        PlatformTransactionManager commitFailingTxManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
                // Transaction begins normally
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
                throw new TransactionSystemException("Simulated commit failure: connection dropped or constraint failed at commit");
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
                // Rollback invoked
            }
        };

        TransactionTemplate realTransactionTemplate = new TransactionTemplate(commitFailingTxManager);

        PasswordResetService serviceWithFailingCommit = new PasswordResetService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                "http://localhost:5173",
                false,
                realTransactionTemplate
        );

        assertThrows(
                TransactionSystemException.class,
                () -> serviceWithFailingCommit.forgotPassword(new ForgotPasswordRequest("john@example.com"))
        );

        verify(entityManager).getReference(User.class, 1L);
        verify(tokenRepository).save(any(PasswordResetToken.class));
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    void forgotPassword_tokenCommittedBeforeEmailDispatched() {
        when(userRepository.findByEmail("john@example.com")).thenReturn(Optional.of(user));
        when(tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        ForgotPasswordResponse response = passwordResetService.forgotPassword(
                new ForgotPasswordRequest("john@example.com")
        );

        assertNotNull(response);
        InOrder inOrder = inOrder(refreshTokenRepository, tokenRepository, entityManager, emailService);
        inOrder.verify(refreshTokenRepository).lockUserTokens(1L);
        inOrder.verify(tokenRepository).findFirstByUserIdOrderByCreatedAtDesc(1L);
        inOrder.verify(tokenRepository).invalidateActiveTokensForUser(eq(1L), any(Instant.class));
        inOrder.verify(entityManager).getReference(User.class, 1L);
        inOrder.verify(tokenRepository).save(any(PasswordResetToken.class));
        inOrder.verify(emailService).sendPasswordResetEmail(eq("john@example.com"), contains("http://localhost:5173/reset-password?token="));
    }
}
