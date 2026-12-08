package com.supportai.config;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Custom Flyway migration strategy configuration.
 * - Docker profile: validates applied migrations on container startup (Flyway::validate).
 * - Production profile: fail-closed safety gate. If an external override (e.g. SPRING_FLYWAY_ENABLED=true)
 *   forces Flyway to enable in production, this strategy throws immediately without executing
 *   Flyway::migrate or Flyway::validate, ensuring zero database connection is made.
 * - Development & Test profiles: no strategy bean is registered; standard Flyway::migrate is used.
 */
@Configuration
public class FlywayConfig {

    @Bean
    @Profile("docker")
    public FlywayMigrationStrategy dockerFlywayMigrationStrategy() {
        return Flyway::validate;
    }

    @Bean
    @Profile("prod")
    public FlywayMigrationStrategy productionFlywayFailClosedStrategy() {
        return flyway -> {
            throw new IllegalStateException(
                    "Flyway execution is strictly disabled in production runtime. " +
                    "Explicitly enabling Flyway (e.g., via spring.flyway.enabled=true) is forbidden. " +
                    "Database migrations must be applied out-of-band via authorized runner / CLI."
            );
        };
    }
}
