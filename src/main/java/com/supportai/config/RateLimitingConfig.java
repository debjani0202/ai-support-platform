package com.supportai.config;

import com.supportai.rate.AtomicGlobalFallbackLimiter;
import com.supportai.rate.ClientIpResolver;
import com.supportai.rate.NanoTicker;
import com.supportai.rate.RateLimitAnomalyLogger;
import com.supportai.rate.RateLimitRegistry;
import com.supportai.rate.RateLimitingFilter;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

@Configuration
@EnableScheduling
public class RateLimitingConfig {

    private static final Logger log = LoggerFactory.getLogger(RateLimitingConfig.class);

    @Bean
    public NanoTicker systemNanoTicker() {
        return NanoTicker.SYSTEM;
    }

    @Bean
    public RateLimitAnomalyLogger rateLimitAnomalyLogger() {
        return new RateLimitAnomalyLogger();
    }

    @Bean
    public AtomicGlobalFallbackLimiter loginFallbackLimiter(
            @Value("${app.security.rate-limit.global.login-ceiling:300}") int ceiling,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker
    ) {
        return new AtomicGlobalFallbackLimiter(ceiling, Duration.ofSeconds(windowSeconds), ticker);
    }

    @Bean
    public AtomicGlobalFallbackLimiter registerFallbackLimiter(
            @Value("${app.security.rate-limit.global.register-ceiling:120}") int ceiling,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker
    ) {
        return new AtomicGlobalFallbackLimiter(ceiling, Duration.ofSeconds(windowSeconds), ticker);
    }

    @Bean
    public AtomicGlobalFallbackLimiter forgotPasswordFallbackLimiter(
            @Value("${app.security.rate-limit.global.forgot-password-ceiling:120}") int ceiling,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker
    ) {
        return new AtomicGlobalFallbackLimiter(ceiling, Duration.ofSeconds(windowSeconds), ticker);
    }

    @Bean
    public AtomicGlobalFallbackLimiter aiClassifyFallbackLimiter(
            @Value("${app.security.rate-limit.global.ai-classify-ceiling:300}") int ceiling,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker
    ) {
        return new AtomicGlobalFallbackLimiter(ceiling, Duration.ofSeconds(windowSeconds), ticker);
    }

    @Bean
    public AtomicGlobalFallbackLimiter aiPriorityFallbackLimiter(
            @Value("${app.security.rate-limit.global.ai-priority-ceiling:300}") int ceiling,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker
    ) {
        return new AtomicGlobalFallbackLimiter(ceiling, Duration.ofSeconds(windowSeconds), ticker);
    }

    @Bean
    @Qualifier("ipRateLimitRegistry")
    public RateLimitRegistry ipRateLimitRegistry(
            @Value("${app.security.rate-limit.registry.ip-max-entries:10000}") int maxEntries,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker,
            AtomicGlobalFallbackLimiter loginFallbackLimiter,
            RateLimitAnomalyLogger anomalyLogger
    ) {
        return new RateLimitRegistry(
                maxEntries,
                Duration.ofSeconds(windowSeconds).toNanos(),
                ticker,
                loginFallbackLimiter,
                anomalyLogger
        );
    }

    @Bean
    @Qualifier("userRateLimitRegistry")
    public RateLimitRegistry userRateLimitRegistry(
            @Value("${app.security.rate-limit.registry.user-max-entries:5000}") int maxEntries,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds,
            NanoTicker ticker,
            AtomicGlobalFallbackLimiter aiClassifyFallbackLimiter,
            RateLimitAnomalyLogger anomalyLogger
    ) {
        return new RateLimitRegistry(
                maxEntries,
                Duration.ofSeconds(windowSeconds).toNanos(),
                ticker,
                aiClassifyFallbackLimiter,
                anomalyLogger
        );
    }

    @Bean
    @Qualifier("accountRateLimitRegistry")
    public RateLimitRegistry accountRateLimitRegistry(
            @Value("${app.security.rate-limit.registry.account-max-entries:5000}") int maxEntries,
            @Value("${app.security.rate-limit.account.window-minutes:15}") long windowMinutes,
            NanoTicker ticker,
            RateLimitAnomalyLogger anomalyLogger
    ) {
        return new RateLimitRegistry(
                maxEntries,
                Duration.ofMinutes(windowMinutes).toNanos(),
                ticker,
                null,
                anomalyLogger
        );
    }

    @Bean
    public RateLimitingFilter rateLimitingFilter(
            @Qualifier("ipRateLimitRegistry") RateLimitRegistry ipRegistry,
            @Qualifier("userRateLimitRegistry") RateLimitRegistry userRegistry,
            ClientIpResolver clientIpResolver,
            ObjectMapper objectMapper,
            @Value("${app.security.rate-limit.endpoints.login.limit:10}") int loginLimit,
            @Value("${app.security.rate-limit.endpoints.register.limit:5}") int registerLimit,
            @Value("${app.security.rate-limit.endpoints.forgot-password.limit:5}") int forgotPasswordLimit,
            @Value("${app.security.rate-limit.endpoints.ai-classify.user-limit:20}") int aiClassifyUserLimit,
            @Value("${app.security.rate-limit.endpoints.ai-classify.ip-limit:60}") int aiClassifyIpLimit,
            @Value("${app.security.rate-limit.endpoints.ai-priority.user-limit:20}") int aiPriorityUserLimit,
            @Value("${app.security.rate-limit.endpoints.ai-priority.ip-limit:60}") int aiPriorityIpLimit,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds
    ) {
        return new RateLimitingFilter(
                ipRegistry,
                userRegistry,
                clientIpResolver,
                objectMapper,
                loginLimit,
                registerLimit,
                forgotPasswordLimit,
                aiClassifyUserLimit,
                aiClassifyIpLimit,
                aiPriorityUserLimit,
                aiPriorityIpLimit,
                windowSeconds
        );
    }

    /**
     * Disables automatic servlet container registration for RateLimitingFilter.
     * The filter is registered explicitly in Spring Security's SecurityFilterChain after
     * BearerTokenAuthenticationFilter to prevent double-execution.
     */
    @Bean
    public FilterRegistrationBean<RateLimitingFilter> rateLimitingFilterRegistration(RateLimitingFilter filter) {
        FilterRegistrationBean<RateLimitingFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public RateLimitMaintenanceTask rateLimitMaintenanceTask(
            @Qualifier("ipRateLimitRegistry") RateLimitRegistry ipRegistry,
            @Qualifier("userRateLimitRegistry") RateLimitRegistry userRegistry,
            @Qualifier("accountRateLimitRegistry") RateLimitRegistry accountRegistry
    ) {
        return new RateLimitMaintenanceTask(ipRegistry, userRegistry, accountRegistry);
    }

    /**
     * Scheduled maintenance task: periodically purges expired and idle entries from all registries.
     */
    public static class RateLimitMaintenanceTask {

        private final RateLimitRegistry ipRegistry;
        private final RateLimitRegistry userRegistry;
        private final RateLimitRegistry accountRegistry;

        public RateLimitMaintenanceTask(
                RateLimitRegistry ipRegistry,
                RateLimitRegistry userRegistry,
                RateLimitRegistry accountRegistry
        ) {
            this.ipRegistry = ipRegistry;
            this.userRegistry = userRegistry;
            this.accountRegistry = accountRegistry;
        }

        @Scheduled(fixedDelayString = "${app.security.rate-limit.maintenance-interval-ms:900000}")
        public void runRegistryMaintenance() {
            int ipEvicted = ipRegistry.sweepExpiredEntries();
            int userEvicted = userRegistry.sweepExpiredEntries();
            int accountEvicted = accountRegistry.sweepExpiredEntries();

            if (ipEvicted > 0 || userEvicted > 0 || accountEvicted > 0) {
                log.info("[RateLimitRegistry] Maintenance sweep evicted expired entries - IP: {}, User: {}, Account: {}",
                        ipEvicted, userEvicted, accountEvicted);
            }
        }
    }
}
