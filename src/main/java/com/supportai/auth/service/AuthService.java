
package com.supportai.auth.service;

import com.supportai.auth.dto.AuthResponse;
import com.supportai.auth.dto.AuthResult;
import com.supportai.auth.dto.ChangePasswordRequest;
import com.supportai.auth.dto.LoginRequest;
import com.supportai.auth.dto.LoginResponse;
import com.supportai.auth.dto.RegisterRequest;
import com.supportai.auth.repository.RefreshTokenRepository;
import com.supportai.security.jwt.JwtService;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.supportai.exception.RateLimitExceededException;
import com.supportai.rate.RateLimitRegistry;
import com.supportai.rate.RateLimitResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class AuthService {

        private static final int MAX_LOGIN_FAILURES = 5;
        private static final long LOGIN_FAILURE_WINDOW_NANOS = Duration.ofMinutes(15).toNanos();
        private static final String DUMMY_BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

        private final UserRepository userRepository;
        private final PasswordEncoder passwordEncoder;
        private final JwtService jwtService;
        private final RefreshTokenService refreshTokenService;
        private final RefreshTokenRepository refreshTokenRepository;
        private final EntityManager entityManager;
        private final RateLimitRegistry accountRateLimitRegistry;

        public AuthService(
                        UserRepository userRepository,
                        PasswordEncoder passwordEncoder,
                        JwtService jwtService,
                        RefreshTokenService refreshTokenService,
                        RefreshTokenRepository refreshTokenRepository,
                        EntityManager entityManager) {
                this(userRepository, passwordEncoder, jwtService, refreshTokenService, refreshTokenRepository, entityManager, null);
        }

        @Autowired
        public AuthService(
                        UserRepository userRepository,
                        PasswordEncoder passwordEncoder,
                        JwtService jwtService,
                        RefreshTokenService refreshTokenService,
                        RefreshTokenRepository refreshTokenRepository,
                        EntityManager entityManager,
                        @Autowired(required = false) @Qualifier("accountRateLimitRegistry") RateLimitRegistry accountRateLimitRegistry) {
                this.userRepository = userRepository;
                this.passwordEncoder = passwordEncoder;
                this.jwtService = jwtService;
                this.refreshTokenService = refreshTokenService;
                this.refreshTokenRepository = refreshTokenRepository;
                this.entityManager = entityManager;
                this.accountRateLimitRegistry = accountRateLimitRegistry;
        }

        @Transactional
        public AuthResponse register(RegisterRequest request) {

                String email = request.email()
                                .trim()
                                .toLowerCase();

                if (userRepository.existsByEmail(email)) {
                        throw new IllegalArgumentException(
                                        "Email is already registered");
                }

                String encodedPassword = passwordEncoder.encode(
                                request.password());

                // Public registration always creates a CUSTOMER.
                User user = new User(
                                request.name().trim(),
                                email,
                                encodedPassword,
                                Role.CUSTOMER);

                User savedUser = userRepository.save(user);

                return toResponse(savedUser);
        }

        @Transactional
        public AuthResult login(LoginRequest request) {

                String email = request.email()
                                .trim()
                                .toLowerCase();

                String accountKey = "ACCT:login:" + email;

                // Pre-auth account failure rate limit check
                if (accountRateLimitRegistry != null) {
                        RateLimitResult throttleCheck = accountRateLimitRegistry.isThrottled(
                                        accountKey,
                                        MAX_LOGIN_FAILURES,
                                        LOGIN_FAILURE_WINDOW_NANOS
                        );
                        if (!throttleCheck.isAllowed()) {
                                throw new RateLimitExceededException(
                                                "Too many failed login attempts for this account. Please try again later.",
                                                throttleCheck.retryAfterSeconds()
                                );
                        }
                }

                Optional<User> userOpt = userRepository.findByEmail(email);

                if (userOpt.isEmpty()) {
                        // Execute constant-time dummy BCrypt hash verification to prevent user enumeration
                        passwordEncoder.matches(request.password(), DUMMY_BCRYPT_HASH);
                        if (accountRateLimitRegistry != null) {
                                accountRateLimitRegistry.recordFailure(
                                                accountKey,
                                                MAX_LOGIN_FAILURES,
                                                LOGIN_FAILURE_WINDOW_NANOS
                                );
                        }
                        throw new IllegalArgumentException(
                                        "Invalid email or password");
                }

                User user = userOpt.get();

                // Step 1: Check the password before acquiring the database lock.
                String initialPasswordHash = user.getPassword();

                if (!passwordEncoder.matches(
                                request.password(),
                                initialPasswordHash)) {
                        if (accountRateLimitRegistry != null) {
                                accountRateLimitRegistry.recordFailure(
                                                accountKey,
                                                MAX_LOGIN_FAILURES,
                                                LOGIN_FAILURE_WINDOW_NANOS
                                );
                        }
                        throw new IllegalArgumentException(
                                        "Invalid email or password");
                }

                // Successful authentication: reset failure counter for this account
                if (accountRateLimitRegistry != null) {
                        accountRateLimitRegistry.reset(accountKey);
                }

                // Step 2: Acquire the user-level advisory lock.
                refreshTokenRepository.lockUserTokens(user.getId());

                // Step 3: Reload the user to obtain the latest committed password hash.
                entityManager.refresh(user);

                // Step 4: Verify that the password was not changed concurrently.
                if (!user.getPassword().equals(initialPasswordHash)) {
                        throw new IllegalArgumentException(
                                        "Invalid email or password");
                }

                // Step 5: Create the refresh token and access token.
                return refreshTokenService.createRefreshToken(user);
        }

        /**
         * Changes the password of the specified user.
         * The caller must obtain userId from the authenticated
         * security context in the controller.
         */
        @Transactional
        public void changePassword(
                        Long userId,
                        ChangePasswordRequest request) {

                // Acquire the user lock before updating the password or revoking tokens.
                refreshTokenRepository.lockUserTokens(userId);

                User user = userRepository.findById(userId)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "User account not found"));

                if (!passwordEncoder.matches(
                                request.currentPassword(),
                                user.getPassword())) {
                        throw new IllegalArgumentException(
                                        "Current password is incorrect");
                }

                if (passwordEncoder.matches(
                                request.newPassword(),
                                user.getPassword())) {
                        throw new IllegalArgumentException(
                                        "New password must be different");
                }

                String encodedPassword = passwordEncoder.encode(
                                request.newPassword());

                user.setPassword(encodedPassword);

                // Revoke all active refresh tokens for this user.
                refreshTokenRepository.revokeAllByUserId(
                                userId,
                                Instant.now());
        }

        @Transactional(readOnly = true)
        public LoginResponse refreshToken(Long currentUserId) {

                User user = userRepository.findById(currentUserId)
                                .orElseThrow(() -> new com.supportai.exception.ResourceNotFoundException(
                                                "User not found with id: " + currentUserId));

                String accessToken = jwtService.generateToken(user);

                return new LoginResponse(
                                user.getId(),
                                user.getName(),
                                user.getEmail(),
                                user.getRole(),
                                accessToken,
                                "Bearer");
        }

        private AuthResponse toResponse(User user) {

                return new AuthResponse(
                                user.getId(),
                                user.getName(),
                                user.getEmail(),
                                user.getRole());
        }
}
