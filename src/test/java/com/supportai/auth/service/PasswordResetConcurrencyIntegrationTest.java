package com.supportai.auth.service;

import com.supportai.auth.dto.ForgotPasswordRequest;
import com.supportai.auth.dto.ForgotPasswordResponse;
import com.supportai.auth.entity.PasswordResetToken;
import com.supportai.auth.repository.PasswordResetTokenRepository;
import com.supportai.common.email.EmailService;
import com.supportai.user.entity.Role;
import com.supportai.user.entity.User;
import com.supportai.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "TEST_DB_PASSWORD", matches = ".+")
class PasswordResetConcurrencyIntegrationTest {

    private static final String GENERIC_MESSAGE =
            "If an account exists with this email address, a password reset link has been sent.";

    @Autowired
    private PasswordResetService passwordResetService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository tokenRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private EmailService emailService;

    private Long testUserId;
    private String testEmail;

    @BeforeEach
    void setUp() {
        // Generate unique email per test run to prevent collisions and preserve existing data
        testEmail = "concurrent_reset_" + UUID.randomUUID() + "@supportai.com";
        User user = new User("Concurrent Test User", testEmail, "encoded-pw-123", Role.CUSTOMER);
        User savedUser = userRepository.save(user);
        testUserId = savedUser.getId();

        // Ensure email delivery does not send real network SMTP messages
        doNothing().when(emailService).sendPasswordResetEmail(anyString(), anyString());
    }

    @AfterEach
    void tearDown() {
        if (testUserId != null) {
            // Clean up strictly by captured test user ID without touching any other records
            jdbcTemplate.update("DELETE FROM password_reset_tokens WHERE user_id = ?", testUserId);
            jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id = ?", testUserId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", testUserId);
        }
    }

    @Test
    void forgotPassword_concurrentRequestsForSameUser_onlyOneTokenCreatedAndDispatched() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        try {
            Future<ForgotPasswordResponse> future1 = executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return passwordResetService.forgotPassword(new ForgotPasswordRequest(testEmail));
            });

            Future<ForgotPasswordResponse> future2 = executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return passwordResetService.forgotPassword(new ForgotPasswordRequest(testEmail));
            });

            assertTrue(readyLatch.await(5, TimeUnit.SECONDS), "Threads failed to reach ready barrier");
            startLatch.countDown(); // Release both threads concurrently

            ForgotPasswordResponse response1 = future1.get(15, TimeUnit.SECONDS);
            ForgotPasswordResponse response2 = future2.get(15, TimeUnit.SECONDS);

            assertNotNull(response1);
            assertNotNull(response2);
            assertEquals(GENERIC_MESSAGE, response1.message());
            assertEquals(GENERIC_MESSAGE, response2.message());

            // Verify database state: exactly ONE active reset token exists for this user
            Optional<PasswordResetToken> tokenOpt = tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(testUserId);
            assertTrue(tokenOpt.isPresent(), "Expected a reset token to be created");

            // Verify email dispatch: exactly ONE email was dispatched (second hit cooldown and suppressed email)
            verify(emailService, times(1)).sendPasswordResetEmail(eq(testEmail), anyString());

            Integer tokenCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ?",
                    Integer.class,
                    testUserId
            );
            assertEquals(1, tokenCount, "Exactly one reset token should have been created in the database");

        } finally {
            executor.shutdownNow();
        }
    }
}
