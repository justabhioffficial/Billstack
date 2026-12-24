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
import java.util.Map;

@Service
@ConditionalOnProperty(name = "billstack.email.provider", havingValue = "emailjs", matchIfMissing = true)
public class EmailJsService implements EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailJsService.class);

    @Value("${emailjs.service_id:}")
    private String serviceId;

    @Value("${emailjs.template_id:}")
    private String templateId;

    @Value("${emailjs.user_id:}")
    private String userId;

    @Value("${emailjs.accessToken:}")
    private String accessToken;

    private final RestTemplate restTemplate;
    private final Environment environment;

    public EmailJsService(Environment environment) {
        this.environment = environment;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3000);
        requestFactory.setReadTimeout(3000);
        this.restTemplate = new RestTemplate(requestFactory);
    }

    private boolean isDevProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains("dev");
    }

    private boolean isConfigured() {
        return serviceId != null && !serviceId.isBlank()
                && templateId != null && !templateId.isBlank()
                && userId != null && !userId.isBlank();
    }

    @Override
    @Async
    public void sendOtpEmail(String toEmail, String otpCode, String purpose) {
        String subject = switch (purpose) {
            case "REGISTRATION_VERIFICATION" -> "Verify Your Dhanvarya Account OTP";
            case "LOGIN" -> "Your Dhanvarya Login OTP";
            case "PASSWORD_RESET" -> "Reset Your Dhanvarya Password OTP";
            default -> "Your Dhanvarya Security Code";
        };

        String message = "Your Dhanvarya verification code is: " + otpCode + ". This code expires in 10 minutes.";
        if (isDevProfile()) {
            logger.info("[DEV ONLY] OTP generated for purpose {} (code: {})", purpose, otpCode);
        } else {
            logger.info("Dispatching OTP email for purpose {}", purpose);
        }
        sendEmailJsWithOtp(toEmail, subject, message, otpCode);
    }

    private void sendEmailJs(String toEmail, String subject, String messageContent) {
        sendEmailJsWithOtp(toEmail, subject, messageContent, "");
    }

    private void sendEmailJsWithOtp(String toEmail, String subject, String messageContent, String otpCode) {
        if (!isConfigured()) {
            logger.warn("[EmailJS] Email provider is not configured (set EMAILJS_SERVICE_ID, EMAILJS_TEMPLATE_ID, EMAILJS_PUBLIC_KEY, EMAILJS_PRIVATE_KEY). Skipping remote dispatch.");
            return;
        }

        try {
            String url = "https://api.emailjs.com/api/v1.0/email/send";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> templateParams = new HashMap<>();
            templateParams.put("email", toEmail);
            templateParams.put("to_email", toEmail);
            templateParams.put("to_name", toEmail);
            templateParams.put("subject", subject);
            templateParams.put("message", messageContent);
            if (otpCode != null && !otpCode.isEmpty()) {
                templateParams.put("otp", otpCode);
                templateParams.put("code", otpCode);
                templateParams.put("otp_code", otpCode);
                templateParams.put("passcode", otpCode);
            }

            Map<String, Object> body = new HashMap<>();
            body.put("service_id", serviceId);
            body.put("template_id", templateId);
            body.put("user_id", userId);
            if (accessToken != null && !accessToken.trim().isEmpty()) {
                body.put("accessToken", accessToken);
            }
            body.put("template_params", templateParams);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            restTemplate.postForEntity(url, request, String.class);
            logger.info("[EmailJS] Email dispatched successfully.");
        } catch (Exception e) {
            logger.warn("[EmailJS] REST dispatch failed: {}", e.getMessage());
        }
    }

    @Override
    @Async
    public void sendWelcomeEmail(String toEmail, String name) {
        sendEmailJs(toEmail, "Welcome to Dhanvarya!", "Hi " + name + ", welcome to Dhanvarya expense management!");
    }

    @Override
    @Async
    public void sendPasswordResetEmail(String toEmail, String resetToken) {
        sendEmailJs(toEmail, "Dhanvarya Password Reset Request", "Your password reset code is: " + resetToken);
    }

    @Override
    @Async
    public void sendPaymentConfirmationEmail(String toEmail, String plan, String amount) {
        sendEmailJs(toEmail, "Dhanvarya Payment Confirmation", "Your payment for " + plan + " (₹" + amount + ") was received successfully.");
    }

    @Override
    @Async
    public void sendMonthlyReportSummaryEmail(String toEmail, String month, String totalSpent) {
        sendEmailJs(toEmail, "Dhanvarya Monthly Summary (" + month + ")", "Your total expense for " + month + " was ₹" + totalSpent);
    }

    @Override
    @Async
    public void sendWeeklyDigestEmail(String toEmail, String name, String summaryContent) {
        sendEmailJs(toEmail, "Dhanvarya Weekly Digest", summaryContent);
    }
}
