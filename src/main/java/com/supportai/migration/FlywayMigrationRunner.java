package com.supportai.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.output.ValidateResult;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Independent out-of-band Flyway migration runner.
 * <p>
 * Operates strictly outside the Spring Boot application container to preserve
 * production fail-closed safeguards. Designed for controlled execution via CLI
 * or automated CD pipelines.
 * <p>
 * Supported operations:
 * <ul>
 *   <li>{@code info} - Inspects discovered and applied migrations without modifying database state.</li>
 *   <li>{@code validate} - Verifies applied migration checksums and order against classpath scripts without modifying state.</li>
 *   <li>{@code migrate} - Applies all pending migrations in sequential order.</li>
 * </ul>
 */
public class FlywayMigrationRunner {

    public static final String DEFAULT_LOCATIONS = "classpath:db/migration";
    public static final String SCHEMA_HISTORY_TABLE = "flyway_schema_history";

    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(?i)(password=)[^&;]*");
    private static final Pattern USER_PASS_URL_PATTERN = Pattern.compile("(?i)(:[^/@:]+@)");

    public record RunnerConfig(String url, String user, String password, String operation) {}

    public static void main(String[] args) {
        int exitCode = runWithArgs(args, System.getenv());
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /**
     * Entrypoint accepting custom environment map (for testability without altering process environment).
     */
    public static int runWithArgs(String[] args, Map<String, String> env) {
        String operation = (args != null && args.length > 0) ? args[0].trim().toLowerCase(Locale.ROOT) : "info";
        try {
            RunnerConfig config = resolveConfig(operation, env);
            execute(config);
            return 0;
        } catch (IllegalArgumentException e) {
            System.err.println("[MIGRATION ERROR] " + e.getMessage());
            return 1;
        } catch (Exception e) {
            System.err.println("[MIGRATION FAILURE] " + e.getMessage());
            return 2;
        }
    }

    /**
     * Resolves and validates connection configuration from environment variables.
     */
    public static RunnerConfig resolveConfig(String operation, Map<String, String> env) {
        if (!Arrays.asList("info", "validate", "migrate").contains(operation)) {
            throw new IllegalArgumentException(
                    "Invalid operation '" + operation + "'. Supported operations: 'info', 'validate', 'migrate'."
            );
        }

        String url = getFirstNonBlank(env, "FLYWAY_URL", "MIGRATION_DB_URL", "SPRING_DATASOURCE_URL");
        String user = getFirstNonBlank(env, "FLYWAY_USER", "MIGRATION_DB_USER", "DB_USER", "SPRING_DATASOURCE_USERNAME");
        String password = getFirstNonBlank(env, "FLYWAY_PASSWORD", "MIGRATION_DB_PASSWORD", "DB_PASSWORD", "SPRING_DATASOURCE_PASSWORD");

        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing database URL. Set FLYWAY_URL, MIGRATION_DB_URL, or SPRING_DATASOURCE_URL."
            );
        }
        if (user == null || user.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing database user. Set FLYWAY_USER, MIGRATION_DB_USER, or DB_USER."
            );
        }
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing database password. Set FLYWAY_PASSWORD, MIGRATION_DB_PASSWORD, or DB_PASSWORD."
            );
        }

        validateDirectEndpoint(url);
        validateTlsRequirement(url);

        return new RunnerConfig(url, user, password, operation);
    }

    /**
     * Rejects Neon connection pooler endpoints (requires direct compute endpoint for DDL).
     */
    public static void validateDirectEndpoint(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains("-pooler.") || lower.contains(".pooler.") || lower.contains(":6543/")) {
            throw new IllegalArgumentException(
                    "Connection to a Neon pooled endpoint is forbidden for migrations. " +
                    "URL targets a connection pooler ('-pooler.' or port 6543). " +
                    "Migrations require the direct compute endpoint to ensure proper DDL locking and transaction semantics."
            );
        }
    }

    /**
     * Enforces sslmode=verify-full for any non-localhost / non-loopback connection.
     */
    public static void validateTlsRequirement(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        boolean isLocal = lower.contains("localhost")
                || lower.contains("127.0.0.1")
                || lower.contains("[::1]")
                || lower.contains("host.docker.internal");

        if (!isLocal) {
            if (!lower.contains("sslmode=verify-full")) {
                throw new IllegalArgumentException(
                        "Remote database migrations require strict TLS certificate and hostname verification. " +
                        "The JDBC URL must include 'sslmode=verify-full'."
                );
            }
        }
    }

    /**
     * Executes the requested Flyway operation.
     */
    public static void execute(RunnerConfig config) {
        String maskedUrl = maskJdbcUrl(config.url());
        System.out.println("================================================================================");
        System.out.println("  SUPPORTAI OUT-OF-BAND FLYWAY MIGRATION RUNNER");
        System.out.println("================================================================================");
        System.out.println("  Operation:  " + config.operation().toUpperCase(Locale.ROOT));
        System.out.println("  Target URL: " + maskedUrl);
        System.out.println("  User:       " + config.user());
        System.out.println("  Locations:  " + DEFAULT_LOCATIONS);
        System.out.println("  Table:      " + SCHEMA_HISTORY_TABLE);
        System.out.println("================================================================================");

        Flyway flyway = Flyway.configure()
                .dataSource(config.url(), config.user(), config.password())
                .locations(DEFAULT_LOCATIONS)
                .table(SCHEMA_HISTORY_TABLE)
                .cleanDisabled(true)
                .baselineOnMigrate(false)
                .load();

        switch (config.operation().toLowerCase(Locale.ROOT)) {
            case "info" -> handleInfo(flyway);
            case "validate" -> handleValidate(flyway);
            case "migrate" -> handleMigrate(flyway);
            default -> throw new IllegalArgumentException("Unknown operation: " + config.operation());
        }
    }

    private static void handleInfo(Flyway flyway) {
        MigrationInfoService infoService = flyway.info();
        MigrationInfo[] all = infoService.all();
        MigrationInfo current = infoService.current();
        MigrationInfo[] pending = infoService.pending();

        System.out.println("Discovered Migrations: " + all.length);
        System.out.println("Current Version:       " + (current != null ? current.getVersion() : "NONE (Pristine Database)"));
        System.out.println("Pending Migrations:    " + pending.length);
        System.out.println("--------------------------------------------------------------------------------");
        System.out.printf("%-10s | %-12s | %-45s | %-10s%n", "Version", "State", "Description", "Type");
        System.out.println("--------------------------------------------------------------------------------");

        for (MigrationInfo info : all) {
            String ver = info.getVersion() != null ? info.getVersion().toString() : "<< Repeatable >>";
            System.out.printf("%-10s | %-12s | %-45s | %-10s%n",
                    ver,
                    info.getState().name(),
                    info.getDescription(),
                    info.getType().name()
            );
        }
        System.out.println("================================================================================");
    }

    private static void handleValidate(Flyway flyway) {
        System.out.println("Validating migrations against target database...");
        ValidateResult result = flyway.validateWithResult();
        if (result.validationSuccessful) {
            System.out.println("[VALIDATION SUCCESSFUL] All migrations match classpath scripts and checksums.");
            System.out.println("Validated " + result.validationSuccessful + " checksums successfully.");
        } else {
            System.err.println("[VALIDATION FAILED] Migration validation error: " + result.getAllErrorMessages());
            throw new IllegalStateException("Flyway validation failed: " + result.getAllErrorMessages());
        }
        System.out.println("================================================================================");
    }

    private static void handleMigrate(Flyway flyway) {
        System.out.println("Executing pending Flyway migrations...");
        MigrateResult result = flyway.migrate();
        System.out.println("Migrations Executed:    " + result.migrationsExecuted);
        System.out.println("Initial Schema Version: " + (result.initialSchemaVersion != null ? result.initialSchemaVersion : "0 (Clean Database)"));
        System.out.println("Target Schema Version:  " + result.targetSchemaVersion);
        System.out.println("Database Name:          " + result.database);
        System.out.println("Schema History Table:   " + SCHEMA_HISTORY_TABLE);
        System.out.println("[MIGRATION SUCCESSFUL] Database schema is up to date.");
        System.out.println("================================================================================");
    }

    public static String maskJdbcUrl(String url) {
        if (url == null) return "null";
        Matcher m1 = PASSWORD_PATTERN.matcher(url);
        String masked = m1.replaceAll("$1*****");
        Matcher m2 = USER_PASS_URL_PATTERN.matcher(masked);
        return m2.replaceAll(":*****@");
    }

    /**
     * Inspects classpath migration scripts located in {@link #DEFAULT_LOCATIONS}.
     * Returns migration filenames sorted in sequential version order.
     */
    public static java.util.List<String> getDiscoveredMigrationFilenames() {
        java.net.URL resource = FlywayMigrationRunner.class.getClassLoader().getResource("db/migration");
        if (resource == null) {
            return java.util.Collections.emptyList();
        }
        try {
            java.nio.file.Path path = java.nio.file.Path.of(resource.toURI());
            try (var stream = java.nio.file.Files.list(path)) {
                return stream.map(p -> p.getFileName().toString())
                        .filter(name -> name.startsWith("V") && name.endsWith(".sql"))
                        .sorted((a, b) -> {
                            int v1 = Integer.parseInt(a.substring(1, a.indexOf("__")));
                            int v2 = Integer.parseInt(b.substring(1, b.indexOf("__")));
                            return Integer.compare(v1, v2);
                        })
                        .toList();
            }
        } catch (Exception e) {
            return java.util.Collections.emptyList();
        }
    }

    private static String getFirstNonBlank(Map<String, String> env, String... keys) {
        if (env == null) return null;
        for (String k : keys) {
            String val = env.get(k);
            if (val != null && !val.isBlank()) {
                return val.trim();
            }
        }
        return null;
    }
}
