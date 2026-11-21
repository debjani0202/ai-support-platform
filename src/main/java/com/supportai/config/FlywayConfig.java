package com.supportai.config;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
public class FlywayConfig {

    @Bean
    @Profile({"prod", "docker"})
    public FlywayMigrationStrategy flywayMigrationStrategy() {
        return Flyway::validate;
    }
}
