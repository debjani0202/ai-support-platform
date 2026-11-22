package com.supportai.user.cli;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.supportai.config.PasswordConfig;
import com.supportai.security.SecurityConfig;
import com.supportai.user.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AdminProvisioningStartupTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(UserRepository.class, () -> mock(UserRepository.class))
            .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
            .withUserConfiguration(AdminProvisioningRunner.class);

    @Test
    void ordinaryStartup_doesNotLoadAdminProvisioningRunner() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(AdminProvisioningRunner.class);
        });
    }

    @Test
    void explicitProvisioningProperty_loadsAdminProvisioningRunner() {
        contextRunner
                .withPropertyValues("app.admin.provision=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(AdminProvisioningRunner.class);
                });
    }

    @Test
    void nonWebContext_excludesSecurityConfigAndLoadsRunnerWithDependencies() {
        new ApplicationContextRunner()
                .withUserConfiguration(
                        SecurityConfig.class,
                        PasswordConfig.class,
                        AdminProvisioningRunner.class
                )
                .withBean(UserRepository.class, () -> mock(UserRepository.class))
                .withPropertyValues("app.admin.provision=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(SecurityConfig.class);
                    assertThat(context).doesNotHaveBean(SecurityFilterChain.class);
                    assertThat(context).hasSingleBean(AdminProvisioningRunner.class);
                    assertThat(context).hasSingleBean(PasswordEncoder.class);
                    assertThat(context).hasSingleBean(UserRepository.class);
                });
    }
}
