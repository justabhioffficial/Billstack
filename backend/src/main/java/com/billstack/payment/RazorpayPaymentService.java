package com.billstack.payment;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.UnauthorizedException;
import com.billstack.dto.CheckoutResponseDto;
import com.billstack.entity.Payment;
import com.billstack.entity.Subscription;
import com.billstack.entity.User;
import com.billstack.repository.PaymentRepository;
import com.billstack.repository.SubscriptionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

@Service
public class RazorpayPaymentService implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentService.class);
    private static final BigDecimal YEARLY_THRESHOLD = new BigDecimal("999.00");

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final PaymentRepository paymentRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final ObjectMapper objectMapper;

    public RazorpayPaymentService(
            @Value("${billstack.razorpay.key-id:}") String keyId,
            @Value("${billstack.razorpay.key-secret:}") String keySecret,
            @Value("${billstack.razorpay.webhook-secret:}") String webhookSecret,
            PaymentRepository paymentRepository,
            SubscriptionRepository subscriptionRepository,
            ObjectMapper objectMapper
    ) {
        this.keyId = keyId != null ? keyId.trim() : "";
        this.keySecret = keySecret != null ? keySecret.trim() : "";
        this.webhookSecret = webhookSecret != null ? webhookSecret.trim() : "";
        this.paymentRepository = paymentRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.objectMapper = objectMapper;
    }

    public boolean isConfigured() {
        return !keyId.isBlank()
                && !keySecret.isBlank()
                && !keyId.toLowerCase().contains("mock")
                && !keySecret.toLowerCase().contains("mock");
    }

    @Override
    @Transactional
    public CheckoutResponseDto createOrder(User user, String plan, BigDecimal amount) {
        if (!isConfigured()) {
            throw new BadRequestException("Online payments are not configured yet. Please configure live or test Razorpay API keys on the server.");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Invalid subscription amount.");
        }

        String razorpayOrderId = createRazorpayOrderViaApi(amount);
        if (razorpayOrderId == null || razorpayOrderId.isBlank()) {
            throw new BadRequestException("Unable to create payment order with Razorpay right now. Please try again shortly.");
        }

        Payment payment = new Payment();
        payment.setUserId(user.getId());
        payment.setAmount(amount);
        payment.setCurrency("INR");
        payment.setProvider("RAZORPAY");
        payment.setProviderOrderId(razorpayOrderId);
        payment.setStatus("CREATED");
        paymentRepository.save(payment);

        return new CheckoutResponseDto(
                razorpayOrderId,
                keyId,
                amount,
                "INR",
                plan,
                user.getEmail(),
                user.getName()
        );
    }

    private String createRazorpayOrderViaApi(BigDecimal amount) {
        try {
            long amountInPaise = amount.multiply(new BigDecimal(100)).longValueExact();
            String receiptRef = "rcpt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
            String jsonPayload = objectMapper.writeValueAsString(java.util.Map.of(
                    "amount", amountInPaise,
                    "currency", "INR",
                    "receipt", receiptRef
            ));

            HttpURLConnection conn = (HttpURLConnection) URI.create("https://api.razorpay.com/v1/orders").toURL().openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", buildBasicAuth());

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonPayload.getBytes(StandardCharsets.UTF_8));
            }

            int responseCode = conn.getResponseCode();
            if (responseCode == 200 || responseCode == 201) {
                JsonNode json = readJsonResponse(conn);
                String realOrderId = json.path("id").asText("");
                if (!realOrderId.isBlank()) {
                    log.info("Successfully created Razorpay order: {}", realOrderId);
                    return realOrderId;
                }
            } else {
                log.error("Failed to create Razorpay order. HTTP status: {}", responseCode);
            }
        } catch (Exception e) {
            log.error("Exception calling Razorpay orders API: {}", e.getMessage());
        }
        return null;
    }

    @Override
    public boolean verifyPaymentSignature(String orderId, String paymentId, String signature) {
        if (!isConfigured()) {
            return false;
        }
        if (isBlank(orderId) || isBlank(paymentId) || isBlank(signature)) {
            return false;
        }
        try {
            String data = orderId.trim() + "|" + paymentId.trim();
            String expectedSignature = calculateHmacSha256(data, keySecret);
            return constantTimeEquals(expectedSignature, signature.trim().toLowerCase());
        } catch (Exception ex) {
            log.error("Payment signature verification error: {}", ex.getMessage());
            return false;
        }
    }

    @Override
    @Transactional
    public Subscription activateProSubscription(User user, String orderId, String paymentId) {
        if (!isConfigured()) {
            throw new BadRequestException("Online payments are not configured. Subscription cannot be activated.");
        }
        if (isBlank(orderId) || isBlank(paymentId)) {
            throw new BadRequestException("Order ID and Payment ID are required.");
        }

        // 1. Order MUST already exist in our database (never fabricate payment rows!)
        Payment payment = paymentRepository.findByProviderOrderId(orderId.trim())
                .orElseThrow(() -> new BadRequestException("Payment order not found. Please start checkout again."));

        // 2. Order MUST belong to the authenticated user (prevents IDOR order theft)
        if (!user.getId().equals(payment.getUserId())) {
            throw new UnauthorizedException("This payment order does not belong to your account.");
        }

        // 3. Replay protection: order & paymentId can only be activated ONCE
        if ("SUCCESS".equalsIgnoreCase(payment.getStatus())) {
            throw new BadRequestException("This payment order has already been processed.");
        }
        if (paymentRepository.existsByProviderPaymentId(paymentId.trim())) {
            throw new BadRequestException("This payment ID has already been used.");
        }

        // 4. Authoritative server-to-server verification against Razorpay Payments API
        verifyCapturedPaymentWithRazorpay(orderId.trim(), paymentId.trim(), payment.getAmount(), payment.getCurrency());

        // 5. Mark payment SUCCESS atomically
        payment.setProviderPaymentId(paymentId.trim());
        payment.setStatus("SUCCESS");
        paymentRepository.saveAndFlush(payment);

        // 6. Activate Pro with accurate duration matching the paid amount
        int durationDays = payment.getAmount().compareTo(YEARLY_THRESHOLD) >= 0 ? 365 : 30;
        Subscription subscription = subscriptionRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    Subscription s = new Subscription();
                    s.setUserId(user.getId());
                    return s;
                });

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime baseStart = ("PRO".equalsIgnoreCase(subscription.getPlan())
                && "ACTIVE".equalsIgnoreCase(subscription.getStatus())
                && subscription.getCurrentPeriodEnd() != null
                && subscription.getCurrentPeriodEnd().isAfter(now))
                ? subscription.getCurrentPeriodEnd()
                : now;

        subscription.setPlan("PRO");
        subscription.setStatus("ACTIVE");
        if (subscription.getCurrentPeriodStart() == null || !baseStart.isAfter(now)) {
            subscription.setCurrentPeriodStart(now);
        }
        subscription.setCurrentPeriodEnd(baseStart.plusDays(durationDays));
        subscription.setPaymentProvider("RAZORPAY");
        subscription.setProviderSubscriptionId(orderId.trim());

        return subscriptionRepository.save(subscription);
    }

    /**
     * Queries Razorpay directly to confirm the payment really succeeded, matches this order,
     * currency, and exact amount in paise. Package-visible for mocking in unit tests.
     */
    void verifyCapturedPaymentWithRazorpay(String orderId, String paymentId, BigDecimal expectedAmount, String expectedCurrency) {
        try {
            String url = "https://api.razorpay.com/v1/payments/" + java.net.URLEncoder.encode(paymentId, StandardCharsets.UTF_8);
            HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", buildBasicAuth());

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                throw new BadRequestException("Payment could not be confirmed with Razorpay (HTTP " + responseCode + ").");
            }

            JsonNode json = readJsonResponse(conn);
            String status = json.path("status").asText("");
            String remoteOrderId = json.path("order_id").asText("");
            String remoteCurrency = json.path("currency").asText("");
            long remoteAmountPaise = json.path("amount").asLong(-1L);
            long expectedPaise = expectedAmount.multiply(new BigDecimal(100)).longValueExact();

            if (!"captured".equalsIgnoreCase(status) && !"authorized".equalsIgnoreCase(status)) {
                throw new BadRequestException("Payment is not completed (status: " + status + ").");
            }
            if (!orderId.equals(remoteOrderId)) {
                throw new BadRequestException("Payment does not match the requested order.");
            }
            if (!expectedCurrency.equalsIgnoreCase(remoteCurrency)) {
                throw new BadRequestException("Payment currency mismatch.");
            }
            if (remoteAmountPaise != expectedPaise) {
                throw new BadRequestException("Payment amount does not match the order total.");
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to verify payment with Razorpay API: {}", ex.getMessage());
            throw new BadRequestException("Unable to confirm payment status with Razorpay. Subscription was not activated.");
        }
    }

    @Override
    public boolean verifyWebhookSignature(String payload, String signature) {
        if (isBlank(webhookSecret) || webhookSecret.toLowerCase().contains("mock")) {
            return false;
        }
        if (isBlank(payload) || isBlank(signature)) {
            return false;
        }
        try {
            String expectedSignature = calculateHmacSha256(payload, webhookSecret);
            return constantTimeEquals(expectedSignature, signature.trim().toLowerCase());
        } catch (Exception ex) {
            log.error("Webhook signature verification failed: {}", ex.getMessage());
            return false;
        }
    }

    @Override
    @Transactional
    public void handleWebhookEvent(String eventType, String payload) {
        log.info("Processing verified Razorpay webhook event: {}", eventType);
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
            String orderId = paymentEntity.path("order_id").asText("");
            String paymentId = paymentEntity.path("id").asText("");

            if ("payment.failed".equalsIgnoreCase(eventType) && !orderId.isBlank()) {
                paymentRepository.findByProviderOrderId(orderId).ifPresent(p -> {
                    if (!"SUCCESS".equalsIgnoreCase(p.getStatus())) {
                        p.setProviderPaymentId(paymentId);
                        p.setStatus("FAILED");
                        paymentRepository.save(p);
                    }
                });
            }
        } catch (Exception ex) {
            log.warn("Error parsing Razorpay webhook payload: {}", ex.getMessage());
        }
    }

    private String buildBasicAuth() {
        String auth = keyId + ":" + keySecret;
        return "Basic " + Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8));
    }

    private JsonNode readJsonResponse(HttpURLConnection conn) throws Exception {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return objectMapper.readTree(sb.toString());
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private String calculateHmacSha256(String data, String secret) throws Exception {
        Mac sha256HMAC = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        sha256HMAC.init(secretKey);
        byte[] hash = sha256HMAC.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexString = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) hexString.append('0');
            hexString.append(hex);
        }
        return hexString.toString();
    }
}
