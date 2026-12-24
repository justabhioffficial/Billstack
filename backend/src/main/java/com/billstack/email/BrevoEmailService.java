package com.billstack.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional email delivery using Brevo (Sendinblue) HTTP API.
 * Free tier: 300 emails/day, HTTPS-only (works on cloud hosts that block SMTP ports).
 */
@Service
@ConditionalOnProperty(name = "billstack.email.provider", havingValue = "brevo")
public class BrevoEmailService implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailService.class);
    private static final String BREVO_SEND_URL = "https://api.brevo.com/v3/smtp/email";

    @Value("${billstack.email.brevo.api-key:}")
    private String apiKey;

    @Value("${billstack.email.from:noreply@billstack.app}")
    private String fromEmail;

    @Value("${billstack.email.from-name:BillStack}")
    private String fromName;

    private final RestTemplate restTemplate;
    private final Environment environment;

    public BrevoEmailService(Environment environment) {
        this.environment = environment;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restTemplate = new RestTemplate(factory);
    }

    private boolean isDevProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains("dev");
    }

    @Override
    @Async
    public void sendOtpEmail(String toEmail, String otpCode, String purpose) {
        if (isDevProfile()) {
            log.info("[DEV ONLY][Brevo] OTP generated for purpose {} (code: {})", purpose, otpCode);
        }

        String title = switch (purpose) {
            case "REGISTRATION_VERIFICATION" -> "Verify your Dhanvarya email";
            case "LOGIN" -> "Your Dhanvarya login code";
            case "PASSWORD_RESET" -> "Reset your Dhanvarya password";
            default -> "Your Dhanvarya verification code";
        };
        String description = switch (purpose) {
            case "REGISTRATION_VERIFICATION" -> "Use this 6-digit code to verify your email address and activate your Dhanvarya account:";
            case "LOGIN" -> "Use this 6-digit code to sign in to your Dhanvarya account:";
            case "PASSWORD_RESET" -> "Use this 6-digit code to reset your Dhanvarya password:";
            default -> "Use this 6-digit security verification code:";
        };

        String html = buildOtpHtml(title, description, otpCode);
        sendEmail(toEmail, title, html);
    }

    @Override
    @Async
    public void sendWelcomeEmail(String toEmail, String name) {
        String safeName = escapeHtml(name != null ? name : "there");
        String html = "<p>Hi " + safeName + ",</p><p>Welcome to Dhanvarya! Your account is now verified and ready to use.</p>";
        sendEmail(toEmail, "Welcome to Dhanvarya!", html);
    }

    @Override
    @Async
    public void sendPasswordResetEmail(String toEmail, String resetToken) {
        String html = buildOtpHtml("Reset your Dhanvarya password",
                "Use this verification code to reset your password:", resetToken);
        sendEmail(toEmail, "Reset your Dhanvarya password", html);
    }

    @Override
    @Async
    public void sendPaymentConfirmationEmail(String toEmail, String plan, String amount) {
        String html = "<p>Your payment for <strong>" + escapeHtml(plan) + "</strong> (₹" + escapeHtml(amount) + ") has been confirmed.</p>";
        sendEmail(toEmail, "Dhanvarya Payment Confirmation", html);
    }

    @Override
    @Async
    public void sendMonthlyReportSummaryEmail(String toEmail, String month, String totalSpent) {
        String html = "<p>Your expense summary for <strong>" + escapeHtml(month) + "</strong> is ready. Total spent: <strong>₹" + escapeHtml(totalSpent) + "</strong>.</p>";
        sendEmail(toEmail, "Dhanvarya Monthly Summary (" + month + ")", html);
    }

    @Override
    @Async
    public void sendWeeklyDigestEmail(String toEmail, String name, String summaryContent) {
        String html = "<p>Hi " + escapeHtml(name != null ? name : "there") + ",</p><pre>" + escapeHtml(summaryContent) + "</pre>";
        sendEmail(toEmail, "Dhanvarya Weekly Digest", html);
    }

    private void sendEmail(String toEmail, String subject, String htmlContent) {
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("[Brevo] BREVO_API_KEY is not configured. Skipping remote email dispatch.");
            return;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("api-key", apiKey.trim());
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));

            Map<String, Object> body = new HashMap<>();
            body.put("sender", Map.of("name", fromName, "email", fromEmail));
            body.put("to", List.of(Map.of("email", toEmail)));
            body.put("subject", subject);
            body.put("htmlContent", htmlContent);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            restTemplate.postForEntity(BREVO_SEND_URL, request, String.class);
            log.info("[Brevo] Email dispatched successfully.");
        } catch (Exception ex) {
            log.warn("[Brevo] Email dispatch failed: {}", ex.getMessage());
        }
    }

    private String buildOtpHtml(String title, String description, String otpCode) {
        return """
            <!DOCTYPE html>
            <html>
            <body style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#f8fafc;padding:24px;margin:0;">
              <div style="max-width:480px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;padding:32px;">
                <h2 style="margin:0 0 12px 0;color:#0f172a;font-size:20px;">%s</h2>
                <p style="margin:0 0 20px 0;color:#475569;font-size:14px;line-height:1.5;">%s</p>
                <div style="background:#f1f5f9;border:1px solid #cbd5e1;border-radius:8px;padding:18px;text-align:center;font-family:monospace;font-size:32px;font-weight:700;letter-spacing:8px;color:#1d4ed8;">
                  %s
                </div>
                <p style="margin:20px 0 0 0;color:#64748b;font-size:12px;line-height:1.5;">
                  This code expires in <strong>10 minutes</strong>. If you did not request this code, you can safely ignore this email.
                </p>
              </div>
            </body>
            </html>
            """.formatted(escapeHtml(title), escapeHtml(description), escapeHtml(otpCode));
    }

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
