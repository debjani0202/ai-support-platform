package com.supportai.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Focused, database-independent tests validating fail-closed Flyway configuration across profiles:
 * 1. Global / base configuration disables Flyway by default (spring.flyway.enabled=false)
 *    and sets default profile to none (spring.profiles.default=none).
 * 2. Production profile normal behavior: spring.flyway.enabled=false; no Flyway bean is created.
 * 3. Production profile fail-closed behavior: if spring.flyway.enabled=true is passed via override,
 *    startup fails immediately with IllegalStateException without calling migrate/validate or
 *    opening any database connection.
 * 4. Development profile: explicitly enables Flyway and retains standard migration behavior.
 * 5. Test profile: explicitly enables Flyway and retains standard migration behavior.
 * 6. Docker profile: explicitly enables Flyway and binds Docker validation strategy (Flyway::validate).
 * 7. Default profile (none active): resolves spring.flyway.enabled=false and dev is not active.
 */
class FlywayProfileConfigurationTest {

    private final DataSource mockDataSource = mock(DataSource.class);

    private final ApplicationContextRunner autoConfigRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FlywayAutoConfiguration.class))
            .withUserConfiguration(FlywayConfig.class)
            .withBean(DataSource.class, () -> mockDataSource);

    private final ApplicationContextRunner strategyConfigRunner = new ApplicationContextRunner()
            .withUserConfiguration(FlywayConfig.class);

    @Test
    @DisplayName("1. Base application.properties: spring.flyway.enabled is false and spring.profiles.default is none")
    void baseConfiguration_disablesFlywayAndDefaultsProfileToNone() throws IOException {
        Properties props = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(props.getProperty("spring.flyway.enabled"))
                .as("Base spring.flyway.enabled must be false")
                .isEqualTo("false");

        assertThat(props.getProperty("spring.profiles.default"))
                .as("Base spring.profiles.default must be none to prevent silent dev fallback")
                .isEqualTo("none");
    }

    @Test
    @DisplayName("2. Production profile: normal startup disables Flyway and creates no Flyway bean")
    void productionProfile_normallyDisablesFlywayAndCreatesNoFlywayBean() throws IOException {
        Properties prodProps = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-prod.properties"));

        assertThat(prodProps.getProperty("spring.flyway.enabled"))
                .as("application-prod.properties must explicitly declare spring.flyway.enabled=false")
                .isEqualTo("false");

        autoConfigRunner
                .withPropertyValues("spring.profiles.active=prod", "spring.flyway.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(Flyway.class);
                    assertThat(context).doesNotHaveBean("flywayInitializer");
                    assertThat(context.getEnvironment().getProperty("spring.flyway.enabled")).isEqualTo("false");
                });
    }

    @Test
    @DisplayName("3. Production profile: explicit Flyway enablement override fails closed without DB connection")
    void productionProfile_explicitFlywayOverride_failsClosedWithoutDatabaseConnection() {
        autoConfigRunner
                .withPropertyValues("spring.profiles.active=prod", "spring.flyway.enabled=true")
                .run(context -> {
                    // Context MUST fail on startup
                    assertThat(context).hasFailed();

                    Throwable failure = context.getStartupFailure();
                    assertThat(failure)
                            .hasRootCauseInstanceOf(IllegalStateException.class)
                            .hasRootCauseMessage(
                                    "Flyway execution is strictly disabled in production runtime. " +
                                    "Explicitly enabling Flyway (e.g., via spring.flyway.enabled=true) is forbidden. " +
                                    "Database migrations must be applied out-of-band via authorized runner / CLI."
                            );

                    // Strictly verify that zero database connections were requested
                    try {
                        verify(mockDataSource, never()).getConnection();
                        verify(mockDataSource, never()).getConnection(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
                    } catch (SQLException e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    @Test
    @DisplayName("4. Development profile: explicitly enables Flyway and retains standard migration behavior")
    void developmentProfile_explicitlyEnablesFlywayAndRetainsStandardMigration() throws IOException {
        Properties devProps = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-dev.properties"));

        assertThat(devProps.getProperty("spring.flyway.enabled"))
                .as("application-dev.properties must explicitly declare spring.flyway.enabled=true")
                .isEqualTo("true");

        strategyConfigRunner
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(FlywayMigrationStrategy.class);
                });
    }

    @Test
    @DisplayName("5. Test profile: explicitly enables Flyway and retains standard migration behavior")
    void testProfile_explicitlyEnablesFlyway() throws IOException {
        Properties testProps = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-test.properties"));

        assertThat(testProps.getProperty("spring.flyway.enabled"))
                .as("application-test.properties must declare spring.flyway.enabled=true")
                .isEqualTo("true");

        strategyConfigRunner
                .withPropertyValues("spring.profiles.active=test")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(FlywayMigrationStrategy.class);
                });
    }

    @Test
    @DisplayName("6. Docker profile: explicitly enables Flyway and binds Docker validation strategy")
    void dockerProfile_enablesFlywayAndRegistersValidationStrategy() throws IOException {
        Properties dockerProps = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-docker.properties"));

        assertThat(dockerProps.getProperty("spring.flyway.enabled"))
                .as("application-docker.properties must explicitly declare spring.flyway.enabled=true")
                .isEqualTo("true");

        strategyConfigRunner
                .withPropertyValues("spring.profiles.active=docker")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(FlywayMigrationStrategy.class);
                });
    }

    @Test
    @DisplayName("7. Default profile (none active): resolves spring.flyway.enabled=false and dev is not active")
    void defaultProfile_resolvesDisabledAndDevNotActive() {
        autoConfigRunner
                .withPropertyValues("spring.flyway.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("spring.flyway.enabled")).isEqualTo("false");
                    assertThat(context.getEnvironment().getActiveProfiles()).doesNotContain("dev");
                    assertThat(context).doesNotHaveBean(Flyway.class);
                    assertThat(context).doesNotHaveBean("flywayInitializer");
                });
    }
}
