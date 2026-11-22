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
import com.supportai.rate.RateLimitRegistry;
import com.supportai.rate.RateLimitResult;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private static final String GENERIC_FORGOT_PASSWORD_MESSAGE =
            "If an account exists with this email address, a password reset link has been sent.";
    private static final long TOKEN_VALIDITY_MINUTES = 10;
    private static final long COOLDOWN_SECONDS = 60;
    private static final int MAX_FORGOT_PASSWORD_REQUESTS = 3;
    private static final long FORGOT_PASSWORD_WINDOW_NANOS = Duration.ofMinutes(15).toNanos();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final EntityManager entityManager;
    private final String frontendUrl;
    private final boolean exposeDevLink;
    private final TransactionOperations transactionOperations;
    private final RateLimitRegistry accountRateLimitRegistry;
    private final SecureRandom secureRandom = new SecureRandom();

    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            EntityManager entityManager,
            String frontendUrl,
            boolean exposeDevLink,
            TransactionOperations transactionOperations
    ) {
        this(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                frontendUrl,
                exposeDevLink,
                transactionOperations,
                null
        );
    }

    @Autowired
    public PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            EntityManager entityManager,
            @Value("${app.frontend.url:http://localhost:5173}") String frontendUrl,
            @Value("${app.auth.password-reset.expose-dev-link:false}") boolean exposeDevLink,
            TransactionOperations transactionOperations,
            @Autowired(required = false) @Qualifier("accountRateLimitRegistry") RateLimitRegistry accountRateLimitRegistry
    ) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.tokenRepository = Objects.requireNonNull(tokenRepository, "tokenRepository must not be null");
        this.refreshTokenRepository = Objects.requireNonNull(refreshTokenRepository, "refreshTokenRepository must not be null");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "passwordEncoder must not be null");
        this.emailService = Objects.requireNonNull(emailService, "emailService must not be null");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager must not be null");
        this.frontendUrl = frontendUrl;
        this.exposeDevLink = exposeDevLink;
        this.transactionOperations = Objects.requireNonNull(transactionOperations, "transactionOperations must not be null");
        this.accountRateLimitRegistry = accountRateLimitRegistry;
    }

    PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            EntityManager entityManager,
            String frontendUrl,
            boolean exposeDevLink
    ) {
        this(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                frontendUrl,
                exposeDevLink,
                TransactionOperations.withoutTransaction()
        );
    }

    PasswordResetService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            EmailService emailService,
            EntityManager entityManager,
            String frontendUrl
    ) {
        this(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                emailService,
                entityManager,
                frontendUrl,
                false,
                TransactionOperations.withoutTransaction()
        );
    }

    private record ResetTokenDispatchInfo(
            boolean isCooldownActive,
            String email,
            String resetLink,
            Long userId
    ) {
        static ResetTokenDispatchInfo cooldownActive() {
            return new ResetTokenDispatchInfo(true, null, null, null);
        }

        static ResetTokenDispatchInfo ready(String email, String resetLink, Long userId) {
            return new ResetTokenDispatchInfo(false, email, resetLink, userId);
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
        if (request.email() == null || request.email().isBlank()) {
            log.warn("[PasswordResetService] Forgot-password request rejected: email is null or blank");
            return new ForgotPasswordResponse(GENERIC_FORGOT_PASSWORD_MESSAGE);
        }

        String email = request.email().trim().toLowerCase();
        String accountKey = "ACCT:forgot:" + email;

        // Account-level forgot-password rate limit check (3 attempts per 15 minutes)
        if (accountRateLimitRegistry != null) {
            RateLimitResult throttleCheck = accountRateLimitRegistry.isThrottled(
                    accountKey,
                    MAX_FORGOT_PASSWORD_REQUESTS,
                    FORGOT_PASSWORD_WINDOW_NANOS
            );
            if (!throttleCheck.isAllowed()) {
                log.info("[PasswordResetService] Account-level forgot-password rate limit exceeded for masked email: {}. Suppressing token generation.",
                        maskEmail(email));
                return new ForgotPasswordResponse(GENERIC_FORGOT_PASSWORD_MESSAGE);
            }
            accountRateLimitRegistry.recordFailure(
                    accountKey,
                    MAX_FORGOT_PASSWORD_REQUESTS,
                    FORGOT_PASSWORD_WINDOW_NANOS
            );
        }

        log.info("[PasswordResetService] Processing forgot-password request for masked email: {}", maskEmail(email));

        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isEmpty()) {
            log.info("[PasswordResetService] No user account found for masked email: {}; returning generic response", maskEmail(email));
            return new ForgotPasswordResponse(GENERIC_FORGOT_PASSWORD_MESSAGE);
        }

        User initialUser = userOpt.get();
        Long userId = initialUser.getId();
        String userEmail = initialUser.getEmail();

        ResetTokenDispatchInfo dispatchInfo = transactionOperations.execute(status -> {
            // Lock user tokens before checking cooldown, invalidating tokens, or creating new tokens.
            // Serializes concurrent forgot-password requests for the same user.
            refreshTokenRepository.lockUserTokens(userId);

            // 60-second cooldown check to prevent spamming
            Optional<PasswordResetToken> latestTokenOpt =
                    tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(userId);
            if (latestTokenOpt.isPresent() && latestTokenOpt.get().getCreatedAt() != null) {
                long secondsSinceLast = Duration.between(latestTokenOpt.get().getCreatedAt(), Instant.now()).getSeconds();
                if (secondsSinceLast < COOLDOWN_SECONDS) {
                    long remainingCooldown = COOLDOWN_SECONDS - secondsSinceLast;
                    log.info("[PasswordResetService] Cooldown active for user ID: {} ({}s remaining); suppressing new token generation and email dispatch",
                            userId, remainingCooldown);
                    return ResetTokenDispatchInfo.cooldownActive();
                }
            }

            // Invalidate any existing active tokens for this user
            tokenRepository.invalidateActiveTokensForUser(userId, Instant.now());

            // Obtain MANAGED User reference inside the active transaction's persistence context
            User managedUser = entityManager.getReference(User.class, userId);

            // Generate 32-byte secure random token
            byte[] tokenBytes = new byte[32];
            secureRandom.nextBytes(tokenBytes);
            String rawToken = HexFormat.of().formatHex(tokenBytes);

            String tokenHash = hashToken(rawToken);
            Instant expiresAt = Instant.now().plus(Duration.ofMinutes(TOKEN_VALIDITY_MINUTES));

            // Construct PasswordResetToken strictly using the MANAGED User entity
            PasswordResetToken resetToken = new PasswordResetToken(managedUser, tokenHash, expiresAt);
            tokenRepository.save(resetToken);

            String baseUrl = frontendUrl.replaceAll("/+$", "");
            String resetLink = baseUrl + "/reset-password?token=" + rawToken;

            return ResetTokenDispatchInfo.ready(userEmail, resetLink, userId);
        });

        if (dispatchInfo == null || dispatchInfo.isCooldownActive()) {
            return new ForgotPasswordResponse(GENERIC_FORGOT_PASSWORD_MESSAGE);
        }

        log.info("[PasswordResetService] User ID: {} verified. Token committed with {}m validity. Dispatching email outside database transaction",
                dispatchInfo.userId(), TOKEN_VALIDITY_MINUTES);

        try {
            emailService.sendPasswordResetEmail(dispatchInfo.email(), dispatchInfo.resetLink());
            log.info("[PasswordResetService] Forgot-password flow completed successfully for user ID: {}", dispatchInfo.userId());
        } catch (EmailDeliveryException e) {
            log.error("[PasswordResetService] Failed to deliver password reset email for user ID: {} (masked email: {}). Suppressing exception to prevent account enumeration.",
                    dispatchInfo.userId(), maskEmail(dispatchInfo.email()), e);
        }

        String devLink = (exposeDevLink && userOpt.isPresent()) ? dispatchInfo.resetLink() : null;

        return new ForgotPasswordResponse(GENERIC_FORGOT_PASSWORD_MESSAGE, devLink);
    }

    @Transactional(readOnly = true)
    public VerifyResetTokenResponse verifyResetToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return new VerifyResetTokenResponse(false, "Invalid or missing password reset token");
        }

        String tokenHash = hashToken(rawToken.trim());
        Optional<PasswordResetToken> tokenOpt = tokenRepository.findByTokenHash(tokenHash);

        if (tokenOpt.isEmpty()) {
            return new VerifyResetTokenResponse(false, "Invalid or expired password reset token");
        }

        PasswordResetToken token = tokenOpt.get();

        if (token.isUsed()) {
            return new VerifyResetTokenResponse(false, "This password reset token has already been used");
        }

        if (token.isExpired()) {
            return new VerifyResetTokenResponse(false, "This password reset token has expired");
        }

        return new VerifyResetTokenResponse(true, "Token is valid");
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (request.token() == null || request.token().isBlank()) {
            throw new IllegalArgumentException("Invalid or expired password reset token");
        }

        String tokenHash = hashToken(request.token().trim());

        // 1. Unlocked lookup to discover the token's associated user ID
        PasswordResetToken initialToken = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired password reset token"));

        Long userId = initialToken.getUser().getId();

        // 2. Acquire user-level PostgreSQL advisory lock
        refreshTokenRepository.lockUserTokens(userId);

        // 3. Re-read reset token using pessimistic write lock while user advisory lock is held
        PasswordResetToken token = tokenRepository.findByTokenHashWithLock(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired password reset token"));

        // 4. Synchronize entity state with committed database state to prevent JPA L1 cache staleness
        if (entityManager != null) {
            entityManager.refresh(token);
            if (token.getUser() != null) {
                entityManager.refresh(token.getUser());
            }
        }

        // 5. Revalidate token state after acquiring the lock and refreshing
        if (token.isUsed()) {
            throw new IllegalArgumentException("This password reset token has already been used");
        }

        if (token.isExpired()) {
            throw new IllegalArgumentException("This password reset token has expired");
        }

        if (!token.getUser().getId().equals(userId)) {
            throw new IllegalArgumentException("Invalid or expired password reset token");
        }

        User user = token.getUser();

        // 6. Validate that the new password differs from the fresh current password
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new IllegalArgumentException("New password must be different from current password");
        }

        // 7. Update user password
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        // Explicitly flush pending user updates to PostgreSQL before bulk revocation
        // (because @Modifying(clearAutomatically = true) clears the persistence context)
        if (entityManager != null) {
            entityManager.flush();
        }

        // 8. Revoke all active refresh tokens for the user
        refreshTokenRepository.revokeAllByUserId(userId, Instant.now());

        // 9. Mark the reset token as used and persist
        token.setUsedAt(Instant.now());
        tokenRepository.save(token);

        if (entityManager != null) {
            entityManager.flush();
        }
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "[EMPTY]";
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 0 || atIndex == email.length() - 1) {
            return "[INVALID]";
        }
        String local = email.substring(0, atIndex);
        String domain = email.substring(atIndex);
        if (local.length() <= 2) {
            return local.charAt(0) + "***" + domain;
        }
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
    }
}
