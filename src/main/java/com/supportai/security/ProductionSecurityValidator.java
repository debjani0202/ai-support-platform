package com.supportai.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;

/**
 * Production-only startup validator that ensures the application cannot boot with
 * insecure defaults, development flags, or PostgreSQL superuser credentials.
 */
@Component
@Profile("prod")
public class ProductionSecurityValidator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProductionSecurityValidator.class);

    private final boolean cookieSecure;
    private final List<String> corsAllowedOrigins;
    private final String dbUsername;
    private final boolean exposeDevResetLink;
    private final String emailProvider;
    private final String frontendUrl;
    private final String mailUsername;
    private final String mailPassword;
    private final String resendApiKey;
    private final String resendFromAddress;
    private final String attachmentStorageProvider;
    private final String r2Endpoint;
    private final String r2Bucket;
    private final String r2AccessKey;
    private final String r2SecretKey;
    private final String r2Region;
    private final boolean r2ReconciliationEnabled;
    private final boolean r2DedicatedBucketVerified;
    private final String proxySecret;

    /**
     * Backward-compatible constructor for existing tests.
     */
    public ProductionSecurityValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword
    ) {
        this(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword,
                ""
        );
    }

    /**
     * Backward-compatible constructor for email tests with custom Resend API key.
     */
    public ProductionSecurityValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword,
            String resendApiKey
    ) {
        this(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword,
                resendApiKey,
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

    /**
     * Backward-compatible constructor for storage tests.
     */
    public ProductionSecurityValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword,
            String attachmentStorageProvider,
            String r2Endpoint,
            String r2Bucket,
            String r2AccessKey,
            String r2SecretKey,
            String r2Region
    ) {
        this(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword,
                "",
                attachmentStorageProvider,
                r2Endpoint,
                r2Bucket,
                r2AccessKey,
                r2SecretKey,
                r2Region,
                false,
                false,
                "default-valid-test-proxy-secret"
        );
    }

    /**
     * Backward-compatible constructor for storage tests with reconciliation settings.
     */
    public ProductionSecurityValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword,
            String attachmentStorageProvider,
            String r2Endpoint,
            String r2Bucket,
            String r2AccessKey,
            String r2SecretKey,
            String r2Region,
            boolean r2ReconciliationEnabled,
            boolean r2DedicatedBucketVerified
    ) {
        this(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword,
                "",
                attachmentStorageProvider,
                r2Endpoint,
                r2Bucket,
                r2AccessKey,
                r2SecretKey,
                r2Region,
                r2ReconciliationEnabled,
                r2DedicatedBucketVerified,
                "default-valid-test-proxy-secret"
        );
    }

    /**
     * Backward-compatible constructor for tests without explicit Resend sender address.
     */
    public ProductionSecurityValidator(
            boolean cookieSecure,
            List<String> corsAllowedOrigins,
            String dbUsername,
            boolean exposeDevResetLink,
            String emailProvider,
            String frontendUrl,
            String mailUsername,
            String mailPassword,
            String resendApiKey,
            String attachmentStorageProvider,
            String r2Endpoint,
            String r2Bucket,
            String r2AccessKey,
            String r2SecretKey,
            String r2Region,
            boolean r2ReconciliationEnabled,
            boolean r2DedicatedBucketVerified,
            String proxySecret
    ) {
        this(
                cookieSecure,
                corsAllowedOrigins,
                dbUsername,
                exposeDevResetLink,
                emailProvider,
                frontendUrl,
                mailUsername,
                mailPassword,
                resendApiKey,
                "onboarding@resend.dev",
                attachmentStorageProvider,
                r2Endpoint,
                r2Bucket,
                r2AccessKey,
                r2SecretKey,
                r2Region,
                r2ReconciliationEnabled,
                r2DedicatedBucketVerified,
                proxySecret
        );
    }

    @Autowired
    public ProductionSecurityValidator(
            @Value("${app.auth.cookie.secure:false}") boolean cookieSecure,
            @Value("${app.cors.allowed-origins:}") List<String> corsAllowedOrigins,
            @Value("${spring.datasource.username:}") String dbUsername,
            @Value("${app.auth.password-reset.expose-dev-link:false}") boolean exposeDevResetLink,
            @Value("${app.email.provider:}") String emailProvider,
            @Value("${app.frontend.url:}") String frontendUrl,
            @Value("${spring.mail.username:}") String mailUsername,
            @Value("${spring.mail.password:}") String mailPassword,
            @Value("${app.resend.api-key:}") String resendApiKey,
            @Value("${app.resend.from-address:}") String resendFromAddress,
            @Value("${app.attachments.storage-provider:local}") String attachmentStorageProvider,
            @Value("${app.attachments.r2.endpoint:}") String r2Endpoint,
            @Value("${app.attachments.r2.bucket:}") String r2Bucket,
            @Value("${app.attachments.r2.access-key:}") String r2AccessKey,
            @Value("${app.attachments.r2.secret-key:}") String r2SecretKey,
            @Value("${app.attachments.r2.region:auto}") String r2Region,
            @Value("${app.attachments.r2.reconciliation.enabled:false}") boolean r2ReconciliationEnabled,
            @Value("${app.attachments.r2.dedicated-bucket-verified:false}") boolean r2DedicatedBucketVerified,
            @Value("${app.proxy.secret:}") String proxySecret
    ) {
        this.cookieSecure = cookieSecure;
        this.corsAllowedOrigins = corsAllowedOrigins;
        this.dbUsername = dbUsername;
        this.exposeDevResetLink = exposeDevResetLink;
        this.emailProvider = emailProvider;
        this.frontendUrl = frontendUrl;
        this.mailUsername = mailUsername;
        this.mailPassword = mailPassword;
        this.resendApiKey = resendApiKey;
        this.resendFromAddress = resendFromAddress;
        this.attachmentStorageProvider = attachmentStorageProvider;
        this.r2Endpoint = r2Endpoint;
        this.r2Bucket = r2Bucket;
        this.r2AccessKey = r2AccessKey;
        this.r2SecretKey = r2SecretKey;
        this.r2Region = r2Region;
        this.r2ReconciliationEnabled = r2ReconciliationEnabled;
        this.r2DedicatedBucketVerified = r2DedicatedBucketVerified;
        this.proxySecret = proxySecret;
    }

    public void validate() {
        log.info("[ProductionSecurityValidator] Validating production security configuration...");

        // 1. Insecure cookie rejection
        if (!cookieSecure) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.auth.cookie.secure' must be true in production to prevent cookie transmission over unencrypted HTTP."
            );
        }

        // 2. CORS origin validation
        if (corsAllowedOrigins == null || corsAllowedOrigins.isEmpty()) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.cors.allowed-origins' must be configured with explicit production origins."
            );
        }

        for (String origin : corsAllowedOrigins) {
            if (origin == null || origin.isBlank() || origin.equals("*")) {
                throw new IllegalStateException(
                        "Production configuration error: CORS allowed origins must not be blank or contain wildcard '*'."
                );
            }
            String normalized = origin.trim().toLowerCase();
            if (normalized.contains("localhost") || normalized.contains("127.0.0.1")) {
                throw new IllegalStateException(
                        "Production configuration error: CORS allowed origins must not contain localhost or loopback addresses in production: " + origin.trim()
                );
            }
        }

        // 3. Database username validation (reject PostgreSQL superuser)
        if (dbUsername == null || dbUsername.isBlank()) {
            throw new IllegalStateException(
                    "Production configuration error: Database username is missing or blank."
            );
        }

        if (dbUsername.trim().equalsIgnoreCase("postgres")) {
            throw new IllegalStateException(
                    "Production configuration error: Database username cannot be superuser 'postgres' in production. A dedicated least-privilege database user is required."
            );
        }

        // 4. Dev reset link exposure rejection
        if (exposeDevResetLink) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.auth.password-reset.expose-dev-link' must be false in production."
            );
        }

        // 5. Email provider validation (reject console provider, validate allowed providers)
        if (emailProvider == null || emailProvider.isBlank()) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.email.provider' must be configured in production."
            );
        }

        String normalizedEmailProvider = emailProvider.trim().toLowerCase();
        if ("console".equals(normalizedEmailProvider)) {
            throw new IllegalStateException(
                    "Production configuration error: Email provider cannot be 'console' in production. A production email provider such as 'resend' or 'gmail' must be configured."
            );
        }

        if (!"resend".equals(normalizedEmailProvider) && !"gmail".equals(normalizedEmailProvider) && !"smtp".equals(normalizedEmailProvider)) {
            throw new IllegalStateException(
                    "Production configuration error: Unsupported email provider in production: '" + emailProvider.trim()
                            + "'. Supported providers are 'resend', 'gmail', or 'smtp'."
            );
        }

        // 6. Frontend URL validation
        if (frontendUrl == null || frontendUrl.isBlank()) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' must be configured in production."
            );
        }

        String trimmedFrontendUrl = frontendUrl.trim();
        String normalizedFrontendUrl = trimmedFrontendUrl.toLowerCase();
        if (normalizedFrontendUrl.contains("localhost") || normalizedFrontendUrl.contains("127.0.0.1")) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' must not point to localhost in production: " + trimmedFrontendUrl
            );
        }

        // HTTPS URL missing authority or hostname (e.g. "https://", "https:///dashboard")
        if (normalizedFrontendUrl.matches("^https://($|[/?#:].*)")) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' must include a valid host: " + trimmedFrontendUrl
            );
        }

        URI uri;
        try {
            uri = new URI(trimmedFrontendUrl);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' is a malformed URL: " + trimmedFrontendUrl,
                    e
            );
        }

        if (!uri.isAbsolute() || uri.getScheme() == null) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' is a malformed URL: " + trimmedFrontendUrl
            );
        }

        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' must use HTTPS in production: " + trimmedFrontendUrl
            );
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.frontend.url' must include a valid host: " + trimmedFrontendUrl
            );
        }

        // 7. Email credentials validation depending on provider
        if ("resend".equals(normalizedEmailProvider)) {
            if (resendApiKey == null || resendApiKey.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.resend.api-key' must be configured when email provider is resend."
                );
            }
            if (resendFromAddress == null || resendFromAddress.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.resend.from-address' (RESEND_FROM_ADDRESS) must be configured when email provider is resend."
                );
            }
        } else if ("gmail".equals(normalizedEmailProvider) || "smtp".equals(normalizedEmailProvider)) {
            if (mailUsername == null || mailUsername.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'spring.mail.username' must be configured when email provider is " + normalizedEmailProvider + "."
                );
            }
            if (mailPassword == null || mailPassword.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'spring.mail.password' must be configured when email provider is " + normalizedEmailProvider + "."
                );
            }
        }

        // 8. Attachment storage provider validation
        String provider = (attachmentStorageProvider != null) ? attachmentStorageProvider.trim().toLowerCase() : "local";
        if ("r2".equals(provider)) {
            if (r2Endpoint == null || r2Endpoint.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.endpoint' must be configured when attachment storage provider is r2."
                );
            }

            String trimmedEndpoint = r2Endpoint.trim();
            try {
                URI endpointUri = new URI(trimmedEndpoint);
                if (!endpointUri.isAbsolute() || endpointUri.getScheme() == null || endpointUri.getHost() == null) {
                    throw new IllegalStateException(
                            "Production configuration error: 'app.attachments.r2.endpoint' must be a valid absolute URI: " + trimmedEndpoint
                    );
                }
                if (!"https".equalsIgnoreCase(endpointUri.getScheme())) {
                    throw new IllegalStateException(
                            "Production configuration error: 'app.attachments.r2.endpoint' must use HTTPS in production: " + trimmedEndpoint
                    );
                }
            } catch (URISyntaxException e) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.endpoint' is a malformed URI: " + trimmedEndpoint,
                        e
                );
            }

            if (r2Bucket == null || r2Bucket.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.bucket' must be configured when attachment storage provider is r2."
                );
            }

            if (r2AccessKey == null || r2AccessKey.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.access-key' must be configured when attachment storage provider is r2."
                );
            }

            if (r2SecretKey == null || r2SecretKey.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.secret-key' must be configured when attachment storage provider is r2."
                );
            }

            if (r2Region == null || r2Region.isBlank()) {
                throw new IllegalStateException(
                        "Production configuration error: 'app.attachments.r2.region' must be configured when attachment storage provider is r2."
                );
            }
        }

        // 9. Dedicated bucket safeguard for R2 orphan reconciliation
        if (r2ReconciliationEnabled && !r2DedicatedBucketVerified) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.attachments.r2.reconciliation.enabled' is true, but 'app.attachments.r2.dedicated-bucket-verified' (APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED) is false. Dedicated bucket verification acknowledgement is required before enabling orphan reconciliation to prevent accidental deletion of shared bucket contents."
            );
        }

        // 10. Proxy secret validation
        if (proxySecret == null || proxySecret.isBlank()) {
            throw new IllegalStateException(
                    "Production configuration error: 'app.proxy.secret' must be configured in production to secure reverse-proxy trust boundary."
            );
        }

        log.info("[ProductionSecurityValidator] Production security configuration validated successfully.");
    }

    @Override
    public void run(ApplicationArguments args) {
        validate();
    }
}
