package com.supportai.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionSecurityValidatorTest {

    private ProductionSecurityValidator createValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword
    ) {
        return new ProductionSecurityValidator(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword
        );
    }

    private ProductionSecurityValidator createValidatorWithEmail(
            String emailProvider,
            String mailUsername,
            String mailPassword,
            String resendApiKey
    ) {
        return new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                emailProvider,
                "https://support.example.com",
                mailUsername,
                mailPassword,
                resendApiKey
        );
    }

    private ProductionSecurityValidator createValidatorWithResend(
            String resendApiKey,
            String resendFromAddress
    ) {
        return new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "resend",
                "https://support.example.com",
                "",
                "",
                resendApiKey,
                resendFromAddress,
                "local",
                "",
                "",
                "",
                "",
                "auto",
                false,
                false,
                "default-valid-test-proxy-secret"
        );
    }

    private ProductionSecurityValidator createValidProductionValidator() {
        return createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );
    }

    @Test
    @DisplayName("1. Production validator accepts valid production configuration")
    void acceptsValidProductionConfiguration() {
        ProductionSecurityValidator validator = createValidProductionValidator();
        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("2. Production validator rejects insecure cookie configuration (cookieSecure=false)")
    void rejectsInsecureCookieConfiguration() {
        ProductionSecurityValidator validator = createValidator(
                false,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.auth.cookie.secure' must be true in production");
    }

    @Test
    @DisplayName("3. Production validator rejects localhost CORS origins")
    void rejectsLocalhostCorsOrigins() {
        ProductionSecurityValidator validatorWithLocalhost = createValidator(
                true,
                List.of("http://localhost:5173", "https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorWithLocalhost::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must not contain localhost or loopback");

        ProductionSecurityValidator validatorWithIp = createValidator(
                true,
                List.of("http://127.0.0.1:3000"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorWithIp::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must not contain localhost or loopback");
    }

    @Test
    @DisplayName("3b. Production validator rejects wildcard '*' CORS origins")
    void rejectsWildcardCorsOrigins() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("*"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must not be blank or contain wildcard '*'");
    }

    @Test
    @DisplayName("4. Production validator rejects PostgreSQL superuser 'postgres'")
    void rejectsPostgresSuperuser() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "postgres",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Database username cannot be superuser 'postgres' in production");

        ProductionSecurityValidator validatorCaseInsensitive = createValidator(
                true,
                List.of("https://support.example.com"),
                "POSTGRES",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorCaseInsensitive::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Database username cannot be superuser 'postgres' in production");
    }

    @Test
    @DisplayName("5. Production validator rejects console email provider")
    void rejectsConsoleEmailProvider() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "console",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Email provider cannot be 'console' in production");
    }

    @Test
    @DisplayName("6. Production validator rejects development reset-link exposure (exposeDevResetLink=true)")
    void rejectsDevelopmentResetLinkExposure() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                true,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.auth.password-reset.expose-dev-link' must be false in production");
    }

    @Test
    @DisplayName("Production validator rejects localhost frontend URL")
    void rejectsLocalhostFrontendUrl() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "http://localhost:5173",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must not point to localhost in production");
    }

    @Test
    @DisplayName("Production validator rejects gmail provider with missing credentials")
    void rejectsGmailProviderWithMissingCredentials() {
        ProductionSecurityValidator validatorMissingUsername = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "",
                "secret-app-password"
        );

        assertThatThrownBy(validatorMissingUsername::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'spring.mail.username' must be configured when email provider is gmail");

        ProductionSecurityValidator validatorMissingPassword = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                ""
        );

        assertThatThrownBy(validatorMissingPassword::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'spring.mail.password' must be configured when email provider is gmail");
    }

    @Test
    @DisplayName("Production validator accepts valid Resend provider configuration")
    void acceptsResendProviderWithValidApiKey() {
        ProductionSecurityValidator validator = createValidatorWithEmail(
                "resend",
                "",
                "",
                "re_live_1234567890abcdef"
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production validator rejects Resend provider with missing or blank API key")
    void rejectsResendProviderWithMissingApiKey() {
        ProductionSecurityValidator validatorNullKey = createValidatorWithEmail(
                "resend",
                "",
                "",
                null
        );

        assertThatThrownBy(validatorNullKey::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.resend.api-key' must be configured when email provider is resend");

        ProductionSecurityValidator validatorBlankKey = createValidatorWithEmail(
                "resend",
                "",
                "",
                "   "
        );

        assertThatThrownBy(validatorBlankKey::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.resend.api-key' must be configured when email provider is resend");
    }

    @Test
    @DisplayName("Production validator rejects Resend provider with missing or empty sender address")
    void rejectsResendProviderWithMissingSenderAddress() {
        ProductionSecurityValidator validatorNullSender = createValidatorWithResend(
                "re_live_1234567890abcdef",
                null
        );

        assertThatThrownBy(validatorNullSender::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.resend.from-address' (RESEND_FROM_ADDRESS) must be configured when email provider is resend");

        ProductionSecurityValidator validatorEmptySender = createValidatorWithResend(
                "re_live_1234567890abcdef",
                ""
        );

        assertThatThrownBy(validatorEmptySender::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.resend.from-address' (RESEND_FROM_ADDRESS) must be configured when email provider is resend");
    }

    @Test
    @DisplayName("Production validator rejects Resend provider with blank sender address")
    void rejectsResendProviderWithBlankSenderAddress() {
        ProductionSecurityValidator validatorBlankSender = createValidatorWithResend(
                "re_live_1234567890abcdef",
                "   "
        );

        assertThatThrownBy(validatorBlankSender::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.resend.from-address' (RESEND_FROM_ADDRESS) must be configured when email provider is resend");
    }

    @Test
    @DisplayName("Production validator accepts explicit onboarding@resend.dev sandbox sender address")
    void acceptsResendProviderWithExplicitSandboxSenderAddress() {
        ProductionSecurityValidator validator = createValidatorWithResend(
                "re_live_1234567890abcdef",
                "onboarding@resend.dev"
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production validator accepts custom Resend sender address")
    void acceptsResendProviderWithCustomSenderAddress() {
        ProductionSecurityValidator validator = createValidatorWithResend(
                "re_live_1234567890abcdef",
                "support@example.com"
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production validator accepts valid SMTP provider configuration")
    void acceptsSmtpProviderWithValidCredentials() {
        ProductionSecurityValidator validator = createValidatorWithEmail(
                "smtp",
                "smtp-user@example.com",
                "smtp-secret-password",
                ""
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production validator rejects SMTP provider with missing credentials")
    void rejectsSmtpProviderWithMissingCredentials() {
        ProductionSecurityValidator validatorMissingUsername = createValidatorWithEmail(
                "smtp",
                "",
                "smtp-secret-password",
                ""
        );

        assertThatThrownBy(validatorMissingUsername::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'spring.mail.username' must be configured when email provider is smtp");

        ProductionSecurityValidator validatorMissingPassword = createValidatorWithEmail(
                "smtp",
                "smtp-user@example.com",
                "",
                ""
        );

        assertThatThrownBy(validatorMissingPassword::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'spring.mail.password' must be configured when email provider is smtp");
    }

    @Test
    @DisplayName("Production validator rejects unsupported email provider")
    void rejectsUnsupportedEmailProvider() {
        ProductionSecurityValidator validator = createValidatorWithEmail(
                "sendgrid",
                "user",
                "pass",
                "key"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported email provider in production: 'sendgrid'");
    }

    @Test
    @DisplayName("Production validator rejects blank or null email provider")
    void rejectsBlankOrNullEmailProvider() {
        ProductionSecurityValidator validatorNull = createValidatorWithEmail(
                null,
                "user",
                "pass",
                "key"
        );

        assertThatThrownBy(validatorNull::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.email.provider' must be configured in production");

        ProductionSecurityValidator validatorBlank = createValidatorWithEmail(
                "   ",
                "user",
                "pass",
                "key"
        );

        assertThatThrownBy(validatorBlank::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.email.provider' must be configured in production");
    }

    @Test
    @DisplayName("Production validator accepts valid HTTPS frontend URL")
    void acceptsValidHttpsFrontendUrl() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://app.support.example.com:8443/portal",
                "support@example.com",
                "secret-app-password"
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Production validator rejects HTTP (non-HTTPS) frontend URL")
    void rejectsHttpFrontendUrl() {
        ProductionSecurityValidator validator = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "http://support.example.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must use HTTPS in production");
    }

    @Test
    @DisplayName("Production validator rejects blank or null frontend URL")
    void rejectsBlankOrNullFrontendUrl() {
        ProductionSecurityValidator validatorNull = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                null,
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorNull::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must be configured in production");

        ProductionSecurityValidator validatorBlank = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "   ",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorBlank::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must be configured in production");
    }

    @Test
    @DisplayName("Production validator rejects malformed frontend URL")
    void rejectsMalformedFrontendUrl() {
        ProductionSecurityValidator validatorNotAUrl = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "not-a-valid-url",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorNotAUrl::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' is a malformed URL");

        ProductionSecurityValidator validatorBadSyntax = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://invalid url with spaces.com",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorBadSyntax::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' is a malformed URL");
    }

    @Test
    @DisplayName("Production validator rejects HTTPS frontend URL without a valid host")
    void rejectsHttpsFrontendUrlWithoutValidHost() {
        ProductionSecurityValidator validatorNoHost = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorNoHost::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must include a valid host");

        ProductionSecurityValidator validatorOnlyPath = createValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https:///dashboard",
                "support@example.com",
                "secret-app-password"
        );

        assertThatThrownBy(validatorOnlyPath::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.frontend.url' must include a valid host");
    }

    private ProductionSecurityValidator createValidatorWithR2(
            String storageProvider,
            String r2Endpoint,
            String r2Bucket,
            String r2AccessKey,
            String r2SecretKey,
            String r2Region,
            boolean reconciliationEnabled,
            boolean dedicatedBucketVerified
    ) {
        return new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password",
                storageProvider,
                r2Endpoint,
                r2Bucket,
                r2AccessKey,
                r2SecretKey,
                r2Region,
                reconciliationEnabled,
                dedicatedBucketVerified
        );
    }

    @Test
    @DisplayName("Production R2 configuration with missing or blank endpoint fails validation")
    void r2MissingEndpoint_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "",
                "prod-bucket",
                "access-key",
                "secret-key",
                "auto",
                false,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.attachments.r2.endpoint' must be configured");
    }

    @Test
    @DisplayName("Production R2 configuration with non-HTTPS endpoint fails validation")
    void r2NonHttpsEndpoint_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "http://test.r2.cloudflarestorage.com",
                "prod-bucket",
                "access-key",
                "secret-key",
                "auto",
                false,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must use HTTPS in production");
    }

    @Test
    @DisplayName("Production R2 configuration with missing or blank bucket fails validation")
    void r2MissingBucket_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test.r2.cloudflarestorage.com",
                "",
                "access-key",
                "secret-key",
                "auto",
                false,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.attachments.r2.bucket' must be configured");
    }

    @Test
    @DisplayName("Production R2 configuration with missing or blank access key fails validation")
    void r2MissingAccessKey_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test.r2.cloudflarestorage.com",
                "prod-bucket",
                "",
                "secret-key",
                "auto",
                false,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.attachments.r2.access-key' must be configured");
    }

    @Test
    @DisplayName("Production R2 configuration with missing or blank secret key fails validation")
    void r2MissingSecretKey_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test.r2.cloudflarestorage.com",
                "prod-bucket",
                "access-key",
                "",
                "auto",
                false,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.attachments.r2.secret-key' must be configured");
    }

    @Test
    @DisplayName("Valid production R2 configuration passes validation successfully")
    void validR2Configuration_passesValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test-account-id.r2.cloudflarestorage.com",
                "production-bucket",
                "valid-access-key",
                "valid-secret-key",
                "auto",
                false,
                false
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("When storage-provider=local, R2 credentials are NOT required in production")
    void localProvider_doesNotRequireR2Credentials() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "local",
                "",
                "",
                "",
                "",
                "",
                false,
                false
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("R2 storage without reconciliation remains valid without dedicated bucket acknowledgement")
    void r2StorageWithoutReconciliation_isValidWithoutDedicatedBucketAcknowledgement() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test-account.r2.cloudflarestorage.com",
                "dedicated-test-bucket",
                "test-access-key",
                "test-secret-key",
                "auto",
                false,
                false
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("R2 reconciliation enabled without dedicated-bucket acknowledgement fails startup validation")
    void r2ReconciliationEnabledWithoutAcknowledgement_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test-account.r2.cloudflarestorage.com",
                "dedicated-test-bucket",
                "test-access-key",
                "test-secret-key",
                "auto",
                true,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED")
                .hasMessageContaining("Dedicated bucket verification acknowledgement is required");
    }

    @Test
    @DisplayName("R2 reconciliation enabled with dedicated-bucket acknowledgement passes startup validation")
    void r2ReconciliationEnabledWithAcknowledgement_passesValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "r2",
                "https://test-account.r2.cloudflarestorage.com",
                "dedicated-test-bucket",
                "test-access-key",
                "test-secret-key",
                "auto",
                true,
                true
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Local storage with reconciliation enabled without acknowledgement fails startup validation")
    void localStorageWithReconciliationEnabledWithoutAcknowledgement_failsValidation() {
        ProductionSecurityValidator validator = createValidatorWithR2(
                "local",
                "",
                "",
                "",
                "",
                "auto",
                true,
                false
        );

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED");
    }

    @Test
    @DisplayName("Production validator rejects missing or blank proxy secret")
    void rejectsMissingOrBlankProxySecret() {
        ProductionSecurityValidator validatorWithNull = new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password",
                "",
                "local",
                "",
                "",
                "",
                "",
                "auto",
                false,
                false,
                null
        );

        assertThatThrownBy(validatorWithNull::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.proxy.secret' must be configured in production");

        ProductionSecurityValidator validatorWithBlank = new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password",
                "",
                "local",
                "",
                "",
                "",
                "",
                "auto",
                false,
                false,
                "   "
        );

        assertThatThrownBy(validatorWithBlank::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'app.proxy.secret' must be configured in production");
    }

    @Test
    @DisplayName("Production validator accepts valid proxy secret")
    void acceptsValidProxySecret() {
        ProductionSecurityValidator validator = new ProductionSecurityValidator(
                true,
                List.of("https://support.example.com"),
                "ai_support_app",
                false,
                "gmail",
                "https://support.example.com",
                "support@example.com",
                "secret-app-password",
                "",
                "local",
                "",
                "",
                "",
                "",
                "auto",
                false,
                false,
                "valid-production-proxy-secret-token"
        );

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }
}
