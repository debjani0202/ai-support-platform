package com.supportai.common.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/**
 * Production email service that delivers password reset emails via Gmail SMTP
 * using Spring's JavaMailSender.
 *
 * Activated when {@code app.email.provider=gmail} or {@code app.email.provider=smtp}.
 */
@Service
@Conditional(GmailEmailService.SmtpOrGmailCondition.class)
public class GmailEmailService implements EmailService {

    static class SmtpOrGmailCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String provider = context.getEnvironment().getProperty("app.email.provider");
            return "gmail".equalsIgnoreCase(provider) || "smtp".equalsIgnoreCase(provider);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(GmailEmailService.class);
    private static final String EMAIL_SUBJECT = "Reset Your Password";
    private static final String DEFAULT_FROM_NAME = "AI Support Platform";

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public GmailEmailService(
            JavaMailSender mailSender,
            @Value("${spring.mail.username:}") String fromAddress
    ) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void sendPasswordResetEmail(String recipientEmail, String resetLink) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            throw new IllegalArgumentException("Recipient email must not be null or blank");
        }
        if (resetLink == null || resetLink.isBlank()) {
            throw new IllegalArgumentException("Reset link must not be null or blank");
        }

        log.info("Sending password reset email to recipient {}", maskEmail(recipientEmail));

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    mimeMessage,
                    MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name()
            );

            helper.setTo(recipientEmail.trim());
            helper.setSubject(EMAIL_SUBJECT);

            String sender = (fromAddress != null && !fromAddress.isBlank())
                    ? fromAddress.trim()
                    : "no-reply@supportai.com";

            try {
                helper.setFrom(sender, DEFAULT_FROM_NAME);
            } catch (UnsupportedEncodingException e) {
                helper.setFrom(sender);
            }

            String htmlContent = buildHtmlContent(resetLink);
            String textContent = buildTextContent(resetLink);

            helper.setText(textContent, htmlContent);

            mailSender.send(mimeMessage);

            log.info("Password reset email sent successfully to recipient {}", maskEmail(recipientEmail));

        } catch (MessagingException | MailException e) {
            log.error("Failed to send password reset email to recipient {}", maskEmail(recipientEmail), e);
            throw new EmailDeliveryException("Failed to send password reset email", e);
        } catch (Exception e) {
            log.error("Unexpected error while sending password reset email to recipient {}", maskEmail(recipientEmail), e);
            throw new EmailDeliveryException("Failed to send password reset email", e);
        }
    }

    private String buildHtmlContent(String resetLink) {
        String escapedLink = HtmlUtils.htmlEscape(resetLink);

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Reset Your Password</title>
                </head>
                <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #f4f5f7; margin: 0; padding: 24px;">
                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width: 600px; margin: 0 auto; background-color: #ffffff; border-radius: 8px; border: 1px solid #e2e8f0; overflow: hidden; box-shadow: 0 1px 3px rgba(0,0,0,0.05);">
                    <tr>
                      <td style="padding: 28px 32px; background-color: #0f172a; text-align: left;">
                        <h1 style="color: #ffffff; font-size: 20px; font-weight: 600; margin: 0;">AI Support Platform</h1>
                      </td>
                    </tr>
                    <tr>
                      <td style="padding: 32px;">
                        <h2 style="font-size: 18px; font-weight: 600; color: #1e293b; margin-top: 0; margin-bottom: 16px;">Password Reset Request</h2>
                        <p style="font-size: 14px; line-height: 22px; color: #475569; margin-bottom: 24px;">
                          We received a request to reset the password for your AI Support Platform account. Click the button below to choose a new password:
                        </p>
                        <div style="text-align: left; margin-bottom: 24px;">
                          <a href="%s" style="display: inline-block; background-color: #2563eb; color: #ffffff; text-decoration: none; font-size: 14px; font-weight: 500; padding: 12px 24px; border-radius: 6px;">Reset Password</a>
                        </div>
                        <p style="font-size: 13px; line-height: 20px; color: #64748b; margin-bottom: 16px;">
                          <strong>Important:</strong> This password reset link is valid for <strong>10 minutes</strong>. After 10 minutes, you will need to request a new link.
                        </p>
                        <p style="font-size: 13px; line-height: 20px; color: #64748b; margin-bottom: 24px;">
                          If the button above does not work, copy and paste the following URL into your browser:<br>
                          <a href="%s" style="color: #2563eb; word-break: break-all;">%s</a>
                        </p>
                        <hr style="border: none; border-top: 1px solid #e2e8f0; margin: 24px 0;">
                        <p style="font-size: 12px; line-height: 18px; color: #94a3b8; margin-bottom: 0;">
                          <strong>Security Notice:</strong> If you did not request a password reset, please ignore this email or contact your platform administrator immediately. Your password will remain unchanged.
                        </p>
                      </td>
                    </tr>
                    <tr>
                      <td style="padding: 16px 32px; background-color: #f8fafc; text-align: center; border-top: 1px solid #e2e8f0;">
                        <p style="font-size: 12px; color: #94a3b8; margin: 0;">
                          &copy; AI Support Platform. All rights reserved.
                        </p>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(escapedLink, escapedLink, escapedLink);
    }

    private String buildTextContent(String resetLink) {
        return """
                AI Support Platform - Password Reset Request

                We received a request to reset the password for your AI Support Platform account.

                To reset your password, please use the following link:
                %s

                Important: This password reset link is valid for 10 minutes. After 10 minutes, you will need to request a new link.

                Security Notice: If you did not request a password reset, please ignore this email or contact your platform administrator immediately. Your password will remain unchanged.

                --
                AI Support Platform
                """.formatted(resetLink);
    }

    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "[EMPTY]";
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 0 || atIndex == email.length() - 1) {
            return "[INVALID]";
        }
        String local = email.substring(0, atIndex);
        String domain = email.substring(atIndex);
        if (local.length() <= 2) {
            return local.charAt(0) + "***" + domain;
        }
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
    }
}
