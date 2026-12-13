package com.supportai.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FlywayMigrationRunnerTest {

    @Test
    @DisplayName("resolveConfig throws when database URL is missing")
    void resolveConfig_missingUrl_throws() {
        Map<String, String> env = Map.of(
                "FLYWAY_USER", "test_user",
                "FLYWAY_PASSWORD", "test_pass"
        );
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.resolveConfig("info", env));
        assertTrue(ex.getMessage().contains("Missing database URL"));
    }

    @Test
    @DisplayName("resolveConfig throws when database user is missing")
    void resolveConfig_missingUser_throws() {
        Map<String, String> env = Map.of(
                "FLYWAY_URL", "jdbc:postgresql://localhost:5432/testdb",
                "FLYWAY_PASSWORD", "test_pass"
        );
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.resolveConfig("info", env));
        assertTrue(ex.getMessage().contains("Missing database user"));
    }

    @Test
    @DisplayName("resolveConfig throws when database password is missing")
    void resolveConfig_missingPassword_throws() {
        Map<String, String> env = Map.of(
                "FLYWAY_URL", "jdbc:postgresql://localhost:5432/testdb",
                "FLYWAY_USER", "test_user"
        );
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.resolveConfig("info", env));
        assertTrue(ex.getMessage().contains("Missing database password"));
    }

    @Test
    @DisplayName("resolveConfig throws on invalid operation name")
    void resolveConfig_invalidOperation_throws() {
        Map<String, String> env = Map.of(
                "FLYWAY_URL", "jdbc:postgresql://localhost:5432/testdb",
                "FLYWAY_USER", "test_user",
                "FLYWAY_PASSWORD", "test_pass"
        );
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.resolveConfig("drop", env));
        assertTrue(ex.getMessage().contains("Invalid operation 'drop'"));
    }

    @Test
    @DisplayName("validateDirectEndpoint rejects Neon pooler URL containing -pooler.")
    void validateDirectEndpoint_poolerUrl_throws() {
        String poolerUrl = "jdbc:postgresql://ep-silent-voice-123456-pooler.ap-southeast-1.aws.neon.tech:5432/ai_support_db?sslmode=verify-full";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.validateDirectEndpoint(poolerUrl));
        assertTrue(ex.getMessage().contains("Connection to a Neon pooled endpoint is forbidden for migrations"));
    }

    @Test
    @DisplayName("validateDirectEndpoint rejects pooler port 6543")
    void validateDirectEndpoint_poolerPort_throws() {
        String poolerPortUrl = "jdbc:postgresql://ep-silent-voice-123456.ap-southeast-1.aws.neon.tech:6543/ai_support_db?sslmode=verify-full";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.validateDirectEndpoint(poolerPortUrl));
        assertTrue(ex.getMessage().contains("port 6543"));
    }

    @Test
    @DisplayName("validateDirectEndpoint accepts direct compute Neon URL")
    void validateDirectEndpoint_directEndpoint_accepted() {
        String directUrl = "jdbc:postgresql://ep-silent-voice-123456.ap-southeast-1.aws.neon.tech:5432/ai_support_db?sslmode=verify-full";
        assertDoesNotThrow(() -> FlywayMigrationRunner.validateDirectEndpoint(directUrl));
    }

    @Test
    @DisplayName("validateTlsRequirement rejects remote URL missing sslmode=verify-full")
    void validateTlsRequirement_remoteWithoutSslmode_throws() {
        String remoteUrl = "jdbc:postgresql://ep-silent-voice-123456.ap-southeast-1.aws.neon.tech:5432/ai_support_db";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.validateTlsRequirement(remoteUrl));
        assertTrue(ex.getMessage().contains("Remote database migrations require strict TLS"));
    }

    @Test
    @DisplayName("validateTlsRequirement rejects remote URL with weak sslmode=require")
    void validateTlsRequirement_remoteWithRequire_throws() {
        String remoteUrl = "jdbc:postgresql://ep-silent-voice-123456.ap-southeast-1.aws.neon.tech:5432/ai_support_db?sslmode=require";
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> FlywayMigrationRunner.validateTlsRequirement(remoteUrl));
        assertTrue(ex.getMessage().contains("sslmode=verify-full"));
    }

    @Test
    @DisplayName("validateTlsRequirement accepts remote URL with sslmode=verify-full")
    void validateTlsRequirement_remoteWithVerifyFull_accepted() {
        String remoteUrl = "jdbc:postgresql://ep-silent-voice-123456.ap-southeast-1.aws.neon.tech:5432/ai_support_db?sslmode=verify-full";
        assertDoesNotThrow(() -> FlywayMigrationRunner.validateTlsRequirement(remoteUrl));
    }

    @Test
    @DisplayName("validateTlsRequirement accepts local URLs without sslmode=verify-full")
    void validateTlsRequirement_localUrls_accepted() {
        assertDoesNotThrow(() -> FlywayMigrationRunner.validateTlsRequirement("jdbc:postgresql://localhost:5435/ai_support_db"));
        assertDoesNotThrow(() -> FlywayMigrationRunner.validateTlsRequirement("jdbc:postgresql://127.0.0.1:5435/ai_support_db"));
        assertDoesNotThrow(() -> FlywayMigrationRunner.validateTlsRequirement("jdbc:postgresql://host.docker.internal:5432/ai_support_db"));
    }

    @Test
    @DisplayName("maskJdbcUrl masks password parameter and embedded user credentials")
    void maskJdbcUrl_masksCorrectly() {
        String urlWithParam = "jdbc:postgresql://localhost:5432/db?password=secretToken123&user=admin";
        String maskedParam = FlywayMigrationRunner.maskJdbcUrl(urlWithParam);
        assertFalse(maskedParam.contains("secretToken123"));
        assertTrue(maskedParam.contains("password=*****"));

        String urlWithEmbedded = "jdbc:postgresql://admin:superSecret@remotehost:5432/db";
        String maskedEmbedded = FlywayMigrationRunner.maskJdbcUrl(urlWithEmbedded);
        assertFalse(maskedEmbedded.contains("superSecret"));
        assertTrue(maskedEmbedded.contains("admin:*****@remotehost"));
    }

    @Test
    @DisplayName("resolveConfig respects environment variable precedence")
    void resolveConfig_fallbackPrecedence() {
        Map<String, String> env = new HashMap<>();
        env.put("SPRING_DATASOURCE_URL", "jdbc:postgresql://localhost:5432/spring_db");
        env.put("FLYWAY_URL", "jdbc:postgresql://localhost:5432/flyway_db");

        env.put("DB_USER", "db_user");
        env.put("FLYWAY_USER", "flyway_user");

        env.put("DB_PASSWORD", "db_pass");
        env.put("FLYWAY_PASSWORD", "flyway_pass");

        FlywayMigrationRunner.RunnerConfig config = FlywayMigrationRunner.resolveConfig("info", env);
        assertEquals("jdbc:postgresql://localhost:5432/flyway_db", config.url());
        assertEquals("flyway_user", config.user());
        assertEquals("flyway_pass", config.password());
        assertEquals("info", config.operation());
    }

    @Test
    @DisplayName("runWithArgs returns 1 on configuration errors")
    void runWithArgs_returns1OnError() {
        int code = FlywayMigrationRunner.runWithArgs(new String[]{"info"}, Map.of());
        assertEquals(1, code);
    }

    @Test
    @DisplayName("Verify classpath migration discovery, exact count (12) and contiguous ordering V1-V12")
    void migrationScripts_discoveryAndContiguousOrderingV1ThroughV12() {
        var files = FlywayMigrationRunner.getDiscoveredMigrationFilenames();
        assertEquals(12, files.size(), "Must discover exactly 12 migration files");

        for (int i = 1; i <= 12; i++) {
            String expectedPrefix = "V" + i + "__";
            String actual = files.get(i - 1);
            assertTrue(actual.startsWith(expectedPrefix),
                    "Migration index " + i + " must start with " + expectedPrefix + " but was " + actual);
        }

        assertEquals("V1__create_tickets_table.sql", files.get(0));
        assertEquals("V2__create_users_table.sql", files.get(1));
        assertEquals("V3__add_ticket_classification_and_ownership.sql", files.get(2));
        assertEquals("V4__create_ticket_comments_table.sql", files.get(3));
        assertEquals("V5__create_ticket_audit_logs_table.sql", files.get(4));
        assertEquals("V6__create_notifications_table.sql", files.get(5));
        assertEquals("V7__create_password_reset_tokens_table.sql", files.get(6));
        assertEquals("V8__add_soft_delete_and_protect_audit_logs.sql", files.get(7));
        assertEquals("V9__create_agent_requests_table.sql", files.get(8));
        assertEquals("V10__create_refresh_tokens_table.sql", files.get(9));
        assertEquals("V11__create_ticket_attachments_table.sql", files.get(10));
        assertEquals("V12__add_missing_foreign_key_indexes_and_remove_redundant_indexes.sql", files.get(11));
    }
}
