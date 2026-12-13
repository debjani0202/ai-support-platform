package com.supportai.common.email;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EmailProviderSelectionTest {

    @Configuration
    static class TestMailConfig {
        @Bean
        JavaMailSender javaMailSender() {
            return mock(JavaMailSender.class);
        }
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestMailConfig.class, ConsoleEmailService.class, GmailEmailService.class, ResendEmailService.class);

    @Test
    void defaultConfiguration_activatesConsoleEmailServiceOnly() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(EmailService.class);
            assertThat(context).hasSingleBean(ConsoleEmailService.class);
            assertThat(context).doesNotHaveBean(GmailEmailService.class);
            assertThat(context).doesNotHaveBean(ResendEmailService.class);

            Map<String, EmailService> beans = context.getBeansOfType(EmailService.class);
            assertThat(beans).hasSize(1);
            assertThat(context.getBean(EmailService.class)).isInstanceOf(ConsoleEmailService.class);
        });
    }

    @Test
    void consoleProvider_activatesConsoleEmailServiceOnly() {
        contextRunner
                .withPropertyValues("app.email.provider=console")
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailService.class);
                    assertThat(context).hasSingleBean(ConsoleEmailService.class);
                    assertThat(context).doesNotHaveBean(GmailEmailService.class);
                    assertThat(context).doesNotHaveBean(ResendEmailService.class);

                    Map<String, EmailService> beans = context.getBeansOfType(EmailService.class);
                    assertThat(beans).hasSize(1);
                    assertThat(context.getBean(EmailService.class)).isInstanceOf(ConsoleEmailService.class);
                });
    }

    @Test
    void gmailProvider_activatesGmailEmailServiceOnly() {
        contextRunner
                .withPropertyValues("app.email.provider=gmail")
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailService.class);
                    assertThat(context).hasSingleBean(GmailEmailService.class);
                    assertThat(context).doesNotHaveBean(ConsoleEmailService.class);
                    assertThat(context).doesNotHaveBean(ResendEmailService.class);

                    Map<String, EmailService> beans = context.getBeansOfType(EmailService.class);
                    assertThat(beans).hasSize(1);
                    assertThat(context.getBean(EmailService.class)).isInstanceOf(GmailEmailService.class);
                });
    }

    @Test
    void smtpProvider_activatesGmailEmailServiceOnly() {
        contextRunner
                .withPropertyValues("app.email.provider=smtp")
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailService.class);
                    assertThat(context).hasSingleBean(GmailEmailService.class);
                    assertThat(context).doesNotHaveBean(ConsoleEmailService.class);
                    assertThat(context).doesNotHaveBean(ResendEmailService.class);

                    Map<String, EmailService> beans = context.getBeansOfType(EmailService.class);
                    assertThat(beans).hasSize(1);
                    assertThat(context.getBean(EmailService.class)).isInstanceOf(GmailEmailService.class);
                });
    }

    @Test
    void resendProvider_activatesResendEmailServiceOnly() {
        contextRunner
                .withPropertyValues("app.email.provider=resend", "app.resend.api-key=re_test_key")
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailService.class);
                    assertThat(context).hasSingleBean(ResendEmailService.class);
                    assertThat(context).doesNotHaveBean(ConsoleEmailService.class);
                    assertThat(context).doesNotHaveBean(GmailEmailService.class);

                    Map<String, EmailService> beans = context.getBeansOfType(EmailService.class);
                    assertThat(beans).hasSize(1);
                    assertThat(context.getBean(EmailService.class)).isInstanceOf(ResendEmailService.class);
                });
    }
}
