package com.supportai.common.email;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.Emails;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ResendEmailServiceTest {

    private Resend resend;
    private Emails emails;
    private ResendEmailService resendEmailService;

    @BeforeEach
    void setUp() {
        resend = mock(Resend.class);
        emails = mock(Emails.class);
        when(resend.emails()).thenReturn(emails);
        resendEmailService = new ResendEmailService(resend, "onboarding@resend.dev");
    }

    @Test
    @DisplayName("Successfully sends password reset email with correct parameters")
    void sendPasswordResetEmail_success_sendsEmailWithCorrectOptions() throws ResendException {
        String recipient = "testuser@example.com";
        String resetLink = "https://support.example.com/reset-password?token=abc-123-xyz";

        CreateEmailResponse response = mock(CreateEmailResponse.class);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

        resendEmailService.sendPasswordResetEmail(recipient, resetLink);

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails, times(1)).send(captor.capture());

        CreateEmailOptions options = captor.getValue();
        assertThat(options.getTo()).contains("testuser@example.com");
        assertThat(options.getFrom()).isEqualTo("AI Support Platform <onboarding@resend.dev>");
        assertThat(options.getSubject()).isEqualTo("Reset Your Password");

        // Verify HTML contents
        String html = options.getHtml();
        assertThat(html).contains("Reset Password");
        assertThat(html).contains(resetLink);
        assertThat(html).contains("href=\"" + resetLink + "\"");
        assertThat(html).contains("10 minutes");
        assertThat(html).contains("Security Notice");

        // Verify Plain text contents
        String text = options.getText();
        assertThat(text).contains("Password Reset Request");
        assertThat(text).contains(resetLink);
        assertThat(text).contains("10 minutes");
        assertThat(text).contains("Security Notice");
    }

    @Test
    @DisplayName("Uses custom from-address when configured")
    void sendPasswordResetEmail_customFromAddress_formatsSenderCorrectly() throws ResendException {
        ResendEmailService customService = new ResendEmailService(resend, "support@mycompany.com");
        CreateEmailResponse response = mock(CreateEmailResponse.class);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

        customService.sendPasswordResetEmail("user@example.com", "https://support.example.com/reset?token=123");

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(captor.capture());

        assertThat(captor.getValue().getFrom()).isEqualTo("AI Support Platform <support@mycompany.com>");
    }

    @Test
    @DisplayName("Preserves existing pre-formatted sender with angle brackets")
    void sendPasswordResetEmail_alreadyFormattedFromAddress_preservesFormat() throws ResendException {
        ResendEmailService customService = new ResendEmailService(resend, "Helpdesk <notifications@mycompany.com>");
        CreateEmailResponse response = mock(CreateEmailResponse.class);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

        customService.sendPasswordResetEmail("user@example.com", "https://support.example.com/reset?token=123");

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(captor.capture());

        assertThat(captor.getValue().getFrom()).isEqualTo("Helpdesk <notifications@mycompany.com>");
    }

    @Test
    @DisplayName("Falls back to onboarding@resend.dev when fromAddress is null or blank")
    void sendPasswordResetEmail_emptyFromAddress_fallsBackToDefault() throws ResendException {
        ResendEmailService fallbackService = new ResendEmailService(resend, "  ");
        CreateEmailResponse response = mock(CreateEmailResponse.class);
        when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

        fallbackService.sendPasswordResetEmail("user@example.com", "https://support.example.com/reset?token=123");

        ArgumentCaptor<CreateEmailOptions> captor = ArgumentCaptor.forClass(CreateEmailOptions.class);
        verify(emails).send(captor.capture());

        assertThat(captor.getValue().getFrom()).isEqualTo("AI Support Platform <onboarding@resend.dev>");
    }

    @Test
    @DisplayName("Wraps ResendException into EmailDeliveryException")
    void sendPasswordResetEmail_resendException_wrapsInEmailDeliveryException() throws ResendException {
        when(emails.send(any(CreateEmailOptions.class)))
                .thenThrow(new ResendException("Invalid API key or domain unauthorized"));

        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail("user@example.com", "https://support.example.com/reset?token=123"))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("Failed to send password reset email via Resend")
                .hasCauseInstanceOf(ResendException.class);
    }

    @Test
    @DisplayName("Wraps generic unexpected Exception into EmailDeliveryException")
    void sendPasswordResetEmail_unexpectedException_wrapsInEmailDeliveryException() throws ResendException {
        when(emails.send(any(CreateEmailOptions.class)))
                .thenThrow(new RuntimeException("Network timeout connecting to api.resend.com"));

        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail("user@example.com", "https://support.example.com/reset?token=123"))
                .isInstanceOf(EmailDeliveryException.class)
                .hasMessageContaining("Failed to send password reset email via Resend")
                .hasCauseInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("Rejects null or blank recipient email with IllegalArgumentException")
    void sendPasswordResetEmail_nullOrBlankRecipient_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail(null, "https://support.example.com/reset"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Recipient email must not be null or blank");

        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail("   ", "https://support.example.com/reset"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Recipient email must not be null or blank");
    }

    @Test
    @DisplayName("Rejects null or blank reset link with IllegalArgumentException")
    void sendPasswordResetEmail_nullOrBlankResetLink_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail("user@example.com", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reset link must not be null or blank");

        assertThatThrownBy(() -> resendEmailService.sendPasswordResetEmail("user@example.com", "  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Reset link must not be null or blank");
    }

    @Test
    @DisplayName("Masks recipient email in logs to prevent PII leakage")
    void sendPasswordResetEmail_masksRecipientEmailInLogs() throws ResendException {
        Logger logger = (Logger) LoggerFactory.getLogger(ResendEmailService.class);
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        logger.addAppender(listAppender);

        try {
            CreateEmailResponse response = mock(CreateEmailResponse.class);
            when(emails.send(any(CreateEmailOptions.class))).thenReturn(response);

            resendEmailService.sendPasswordResetEmail("alexander@domain.com", "https://support.example.com/reset?token=123");

            boolean foundMasked = false;
            for (ILoggingEvent event : listAppender.list) {
                String formatted = event.getFormattedMessage();
                assertThat(formatted).doesNotContain("alexander@domain.com");
                if (formatted.contains("a***r@domain.com")) {
                    foundMasked = true;
                }
            }
            assertThat(foundMasked).isTrue();
        } finally {
            logger.detachAppender(listAppender);
        }
    }
}
