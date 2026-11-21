package com.supportai.common.email;

import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GmailEmailServiceTest {

    private JavaMailSender mailSender;
    private GmailEmailService gmailEmailService;
    private MimeMessage mimeMessage;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        mimeMessage = new MimeMessage(session);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        gmailEmailService = new GmailEmailService(mailSender, "support@example.com");
    }

    @Test
    void sendPasswordResetEmail_validRecipientAndLink_sendsEmailWithCorrectDetails()
            throws MessagingException, IOException {
        String recipient = "user@example.com";
        String resetLink = "http://localhost:5173/reset-password?token=abcdef123456";

        gmailEmailService.sendPasswordResetEmail(recipient, resetLink);

        verify(mailSender).send(mimeMessage);

        Address[] recipients = mimeMessage.getAllRecipients();
        assertNotNull(recipients);
        assertEquals(1, recipients.length);
        assertEquals("user@example.com", recipients[0].toString());

        assertEquals("Reset Your Password", mimeMessage.getSubject());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        mimeMessage.writeTo(out);
        String combinedBody = out.toString(StandardCharsets.UTF_8);

        // Verify clickable link and button in HTML
        assertTrue(combinedBody.contains("Reset Password"), "Email body should contain 'Reset Password' action");
        assertTrue(combinedBody.contains(resetLink), "Email body should include the full reset link");
        assertTrue(combinedBody.contains("href=\"" + resetLink + "\""), "Email body should contain clickable link");

        // Verify 10-minute expiry notice
        assertTrue(combinedBody.contains("10 minutes"), "Email body should contain 10-minute expiry notice");

        // Verify security notice
        assertTrue(
                combinedBody.contains("Security Notice")
                        || combinedBody.contains("If you did not request a password reset"),
                "Email body should contain a security warning for unauthorized requests"
        );
    }

    @Test
    void sendPasswordResetEmail_nullOrBlankFromAddress_fallsBackToDefaultSender()
            throws MessagingException {
        GmailEmailService serviceWithoutFrom = new GmailEmailService(mailSender, "");
        serviceWithoutFrom.sendPasswordResetEmail("user@example.com", "http://localhost:5173/reset-password?token=xyz");

        verify(mailSender).send(mimeMessage);
        Address[] fromAddresses = mimeMessage.getFrom();
        assertNotNull(fromAddresses);
        assertEquals(1, fromAddresses.length);
        assertTrue(fromAddresses[0].toString().contains("no-reply@supportai.com"));
    }

    @Test
    void sendPasswordResetEmail_mailExceptionThrown_wrapsInEmailDeliveryException() {
        doThrow(new MailSendException("SMTP server connection failed"))
                .when(mailSender)
                .send(any(MimeMessage.class));

        EmailDeliveryException ex = assertThrows(
                EmailDeliveryException.class,
                () -> gmailEmailService.sendPasswordResetEmail(
                        "user@example.com",
                        "http://localhost:5173/reset-password?token=test"
                )
        );

        assertEquals("Failed to send password reset email", ex.getMessage());
        assertNotNull(ex.getCause());
        assertTrue(ex.getCause() instanceof MailSendException);
    }

    @Test
    void sendPasswordResetEmail_nullOrBlankRecipient_throwsIllegalArgumentException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> gmailEmailService.sendPasswordResetEmail(null, "http://localhost:5173/reset-password?token=test")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> gmailEmailService.sendPasswordResetEmail("   ", "http://localhost:5173/reset-password?token=test")
        );

        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendPasswordResetEmail_nullOrBlankResetLink_throwsIllegalArgumentException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> gmailEmailService.sendPasswordResetEmail("user@example.com", null)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> gmailEmailService.sendPasswordResetEmail("user@example.com", "   ")
        );

        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendPasswordResetEmail_logsMaskRecipientEmailAndNeverLogFullEmail() {
        Logger logger = (Logger) LoggerFactory.getLogger(GmailEmailService.class);
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        logger.addAppender(listAppender);

        try {
            gmailEmailService.sendPasswordResetEmail(
                    "customer.secret@example.com",
                    "http://localhost:5173/reset-password?token=secret123"
            );

            boolean foundMasked = false;
            for (ILoggingEvent event : listAppender.list) {
                String formatted = event.getFormattedMessage();
                assertFalse(
                        formatted.contains("customer.secret@example.com"),
                        "Log should never contain the raw unmasked recipient email: " + formatted
                );
                assertFalse(
                        formatted.contains("secret123"),
                        "Log should never contain the reset token: " + formatted
                );
                if (formatted.contains("c***t@example.com")) {
                    foundMasked = true;
                }
            }

            assertTrue(foundMasked, "Expected to find masked email 'c***t@example.com' in logs");

        } finally {
            logger.detachAppender(listAppender);
            listAppender.stop();
        }
    }
}
