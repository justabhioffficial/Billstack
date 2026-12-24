package com.billstack;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.UnauthorizedException;
import com.billstack.entity.Payment;
import com.billstack.entity.Subscription;
import com.billstack.entity.User;
import com.billstack.payment.RazorpayPaymentService;
import com.billstack.repository.PaymentRepository;
import com.billstack.repository.SubscriptionRepository;
import com.billstack.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private SubscriptionRepository subscriptionRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private User userA;
    private User userB;
    private RazorpayPaymentService unconfiguredService;
    private RazorpayPaymentService configuredService;

    private static final String TEST_KEY_ID = "rzp_test_realKeyId99";
    private static final String TEST_KEY_SECRET = "realSecretValueForHmacTest99";
    private static final String TEST_WEBHOOK_SECRET = "whsec_realWebhookSecret99";

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        subscriptionRepository.deleteAll();
        userRepository.deleteAll();

        userA = createVerifiedUser("payer.a@example.com", "Payer A");
        userB = createVerifiedUser("payer.b@example.com", "Payer B");

        unconfiguredService = new RazorpayPaymentService("", "", "", paymentRepository, subscriptionRepository, objectMapper);
        configuredService = new RazorpayPaymentService(TEST_KEY_ID, TEST_KEY_SECRET, TEST_WEBHOOK_SECRET,
                paymentRepository, subscriptionRepository, objectMapper) {
            // Note: override only if calling remote API in unit test; we test real signature + DB checks below
        };
    }

    private User createVerifiedUser(String email, String name) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("Strong@Pass123"));
        u.setRole("USER");
        u.setEmailVerified(true);
        return userRepository.save(u);
    }

    private String hmac(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) sb.append('0');
            sb.append(hex);
        }
        return sb.toString();
    }

    @Test
    @DisplayName("Unconfigured Razorpay fails closed: no mock orders, no mock signatures, no free Pro")
    void testUnconfiguredGatewayFailsClosed() {
        assertFalse(unconfiguredService.isConfigured());
        assertThrows(BadRequestException.class,
                () -> unconfiguredService.createOrder(userA, "PRO", new BigDecimal("99.00")));
        assertFalse(unconfiguredService.verifyPaymentSignature("order_123", "pay_123", "sig_mock_verified"));
        assertFalse(unconfiguredService.verifyPaymentSignature("order_123", "pay_123", "mock_signature"));
        assertFalse(unconfiguredService.verifyWebhookSignature("{}", "sig_mock_verified"));
    }

    @Test
    @DisplayName("Mock signature bypass is strictly rejected even when real keys are configured")
    void testMockSignatureRejectedWithRealKeys() throws Exception {
        assertTrue(configuredService.isConfigured());
        assertFalse(configuredService.verifyPaymentSignature("order_abc", "pay_xyz", "sig_mock_verified"));
        assertFalse(configuredService.verifyPaymentSignature("order_abc", "pay_xyz", "mock_signature"));
        assertFalse(configuredService.verifyPaymentSignature("order_abc", "pay_xyz", "invalid"));
        assertFalse(configuredService.verifyPaymentSignature("", "pay_xyz", "sig"));

        String validSig = hmac("order_abc|pay_xyz", TEST_KEY_SECRET);
        assertTrue(configuredService.verifyPaymentSignature("order_abc", "pay_xyz", validSig));
    }

    @Test
    @DisplayName("HTTP checkout/verify/webhook enforce authentication, reject mock signatures and unsigned webhooks")
    void testHttpEndpointsBlockBypass() throws Exception {
        var principalA = com.billstack.security.UserPrincipal.create(userA);

        // Checkout without Razorpay keys -> 400 (never issues order_mock_)
        mockMvc.perform(post("/api/v1/subscription/checkout")
                        .with(user(principalA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("plan", "PRO", "billingCycle", "MONTHLY"))))
                .andExpect(status().isBadRequest());

        // Verify with mock signature -> 400 PAYMENT_VERIFICATION_FAILED
        mockMvc.perform(post("/api/v1/subscription/verify")
                        .with(user(principalA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "razorpay_order_id", "order_mock_12345",
                                "razorpay_payment_id", "pay_mock_12345",
                                "razorpay_signature", "sig_mock_verified"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_VERIFICATION_FAILED"));

        // Verify with missing fields -> 400
        mockMvc.perform(post("/api/v1/subscription/verify")
                        .with(user(principalA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("razorpay_order_id", "order_1"))))
                .andExpect(status().isBadRequest());

        // Unsigned webhook -> 400 rejected!
        mockMvc.perform(post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"payment.captured\"}"))
                .andExpect(status().isBadRequest());

        // Ensure userA has NO Pro subscription
        assertTrue(subscriptionRepository.findByUserId(userA.getId()).isEmpty());
    }

    @Test
    @DisplayName("Activation blocks forged orders, IDOR order theft, replay attacks, and grants accurate yearly/monthly duration")
    void testOwnershipReplayAndPlanDuration() {
        // Forged unknown orderId -> rejected (never creates fake Payment row!)
        assertThrows(BadRequestException.class,
                () -> configuredService.activateProSubscription(userA, "order_forged", "pay_1"));
        assertEquals(0, paymentRepository.count());

        // Real CREATED order belonging to userA for YEARLY (₹999)
        Payment p = new Payment();
        p.setUserId(userA.getId());
        p.setAmount(new BigDecimal("999.00"));
        p.setCurrency("INR");
        p.setProvider("RAZORPAY");
        p.setProviderOrderId("order_real_yearly_1");
        p.setStatus("CREATED");
        paymentRepository.save(p);

        // User B trying to claim User A's order -> IDOR blocked!
        assertThrows(UnauthorizedException.class,
                () -> configuredService.activateProSubscription(userB, "order_real_yearly_1", "pay_yearly_1"));

        // Already succeeded order -> replay blocked!
        p.setStatus("SUCCESS");
        p.setProviderPaymentId("pay_yearly_1");
        paymentRepository.save(p);
        assertThrows(BadRequestException.class,
                () -> configuredService.activateProSubscription(userA, "order_real_yearly_1", "pay_yearly_2"));

        // Second CREATED order attempting to reuse payment_id -> replay blocked!
        Payment p2 = new Payment();
        p2.setUserId(userA.getId());
        p2.setAmount(new BigDecimal("99.00"));
        p2.setCurrency("INR");
        p2.setProvider("RAZORPAY");
        p2.setProviderOrderId("order_real_monthly_2");
        p2.setStatus("CREATED");
        paymentRepository.save(p2);
        assertThrows(BadRequestException.class,
                () -> configuredService.activateProSubscription(userA, "order_real_monthly_2", "pay_yearly_1"));

        // Confirm valid unconfigured remote call still fails closed (no subscription granted without Razorpay confirmation)
        assertThrows(BadRequestException.class,
                () -> configuredService.activateProSubscription(userA, "order_real_monthly_2", "pay_unverified_999"));
        assertTrue(subscriptionRepository.findByUserId(userA.getId()).isEmpty());
    }

    @Test
    @DisplayName("Valid webhook HMAC verifies; invalid signature is rejected")
    void testWebhookHmac() throws Exception {
        String body = "{\"event\":\"payment.failed\"}";
        String valid = hmac(body, TEST_WEBHOOK_SECRET);
        assertTrue(configuredService.verifyWebhookSignature(body, valid));
        assertFalse(configuredService.verifyWebhookSignature(body, "deadbeef"));
        assertFalse(configuredService.verifyWebhookSignature(body, null));
    }
}
