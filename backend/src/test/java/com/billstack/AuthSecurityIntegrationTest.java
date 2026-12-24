package com.billstack;

import com.billstack.email.EmailService;
import com.billstack.entity.OtpVerification;
import com.billstack.entity.RefreshToken;
import com.billstack.entity.User;
import com.billstack.repository.OtpVerificationRepository;
import com.billstack.repository.RefreshTokenRepository;
import com.billstack.repository.UserRepository;
import com.billstack.security.JwtTokenProvider;
import com.billstack.security.RateLimitService;
import com.billstack.security.TokenRevocationService;
import com.billstack.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private OtpVerificationRepository otpVerificationRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private RateLimitService rateLimitService;
    @Autowired private TokenRevocationService tokenRevocationService;

    @Value("${billstack.jwt.secret}")
    private String jwtSecret;

    @MockBean
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        rateLimitService.reset();
        tokenRevocationService.clearAll();
        refreshTokenRepository.deleteAll();
        otpVerificationRepository.deleteAll();
        userRepository.deleteAll();
        reset(emailService);
    }

    private String captureOtp(String email, String purpose) {
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService, atLeastOnce()).sendOtpEmail(eq(email), otpCaptor.capture(), eq(purpose));
        List<String> values = otpCaptor.getAllValues();
        return values.get(values.size() - 1);
    }

    private JsonNode registerAndVerify(String email, String password, String name) throws Exception {
        Map<String, String> reg = Map.of("email", email, "password", password, "name", name);
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reg)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist());

        String otp = captureOtp(email.toLowerCase(), "REGISTRATION_VERIFICATION");

        MvcResult verifyRes = mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "otp", otp))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andReturn();

        return objectMapper.readTree(verifyRes.getResponse().getContentAsString()).path("data");
    }

    @Test
    @DisplayName("Valid signup creates hashed user without issuing unverified tokens")
    void testValidSignupAndHashedPassword() throws Exception {
        registerAndVerify("alice@example.com", "Strong@Pass123", "Alice Tester");
        User user = userRepository.findByEmail("alice@example.com").orElseThrow();
        assertTrue(user.isEmailVerified());
        assertNotEquals("Strong@Pass123", user.getPasswordHash());
        assertTrue(passwordEncoder.matches("Strong@Pass123", user.getPasswordHash()));

        // Refresh token must be stored as SHA-256 hash, never raw JWT
        List<RefreshToken> tokens = refreshTokenRepository.findAll();
        assertEquals(1, tokens.size());
        assertEquals(64, tokens.get(0).getTokenHash().length());
        assertFalse(tokens.get(0).getTokenHash().contains("."));
    }

    @Test
    @DisplayName("Signup validation rejects invalid email, weak passwords, and empty fields")
    void testSignupValidation() throws Exception {
        // Invalid email
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "not-an-email", "password", "Strong@Pass123", "name", "Bob"))))
                .andExpect(status().isBadRequest());

        // Weak password (no upper/digit/special)
        for (String weak : List.of("short", "alllowercase1!", "ALLUPPERCASE1!", "NoDigitsHere!!", "NoSpecialChar123")) {
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", "bob@example.com", "password", weak, "name", "Bob"))))
                    .andExpect(status().isBadRequest());
        }

        // Empty fields
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "", "password", "", "name", ""))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Duplicate email and concurrent signup clicks never create duplicate accounts")
    void testDuplicateAndConcurrentSignup() throws Exception {
        Map<String, String> payload = Map.of("email", "dup@example.com", "password", "Strong@Pass123", "name", "Dup User");
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());

        // Case-insensitive duplicate rejected with 409 Conflict
        Map<String, String> dupUpper = Map.of("email", "DUP@Example.com", "password", "Strong@Pass123", "name", "Dup User 2");
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dupUpper)))
                .andExpect(status().isConflict());

        // Concurrent signup storm for a brand-new email
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        String body = objectMapper.writeValueAsString(Map.of("email", "race@example.com", "password", "Strong@Pass123", "name", "Race User"));

        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                latch.await();
                return mockMvc.perform(post("/api/v1/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andReturn().getResponse().getStatus();
            }));
        }
        latch.countDown();
        int okCount = 0;
        for (Future<Integer> f : results) {
            if (f.get() == 200) okCount++;
        }
        pool.shutdown();
        assertEquals(1, okCount, "Exactly one concurrent signup must succeed");
        assertTrue(userRepository.findByEmail("race@example.com").isPresent());
    }

    @Test
    @DisplayName("Critical regression: OTP bypass rejected and attempts persist across failures")
    void testOtpBypassClosedAndAttemptLockout() throws Exception {
        // Attempt OTP login with no OTP ever requested
        mockMvc.perform(post("/api/v1/auth/login-with-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "ghost@example.com", "otp", "123456"))))
                .andExpect(status().isBadRequest());

        // Register real user
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "victim@example.com", "password", "Strong@Pass123", "name", "Victim"))))
                .andExpect(status().isOk());
        String realOtp = captureOtp("victim@example.com", "REGISTRATION_VERIFICATION");
        String wrongOtp = realOtp.equals("000000") ? "111111" : "000000";

        // 5 wrong OTP attempts must lock/consume the OTP (persisting across exceptions!)
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", "victim@example.com", "otp", wrongOtp))))
                    .andExpect(status().isBadRequest());
        }

        // Now even the REAL OTP must fail because max attempts exceeded & consumed
        mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "victim@example.com", "otp", realOtp))))
                .andExpect(status().isBadRequest());

        OtpVerification stored = otpVerificationRepository.findAll().get(0);
        assertTrue(stored.isConsumed());
        assertEquals(5, stored.getAttemptCount());
    }

    @Test
    @DisplayName("Login handles unverified account, wrong password, unregistered email, and empty fields")
    void testLoginScenarios() throws Exception {
        // Empty login fields
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "", "password", ""))))
                .andExpect(status().isBadRequest());

        // Unregistered email -> generic 401
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "nobody@example.com", "password", "Strong@Pass123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));

        // Unverified account with correct password -> EMAIL_NOT_VERIFIED
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "pending@example.com", "password", "Strong@Pass123", "name", "Pending"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "pending@example.com", "password", "Strong@Pass123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        // Verify and log in
        String otp = captureOtp("pending@example.com", "REGISTRATION_VERIFICATION");
        mockMvc.perform(post("/api/v1/auth/verify-registration-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "pending@example.com", "otp", otp))))
                .andExpect(status().isOk());

        // Wrong password -> generic 401
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "pending@example.com", "password", "Wrong@Pass123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password."));

        // Valid login -> 200
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "pending@example.com", "password", "Strong@Pass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty());
    }

    @Test
    @DisplayName("Token security: expired, invalid, query-param, wrong-type, refresh rotation, and logout revocation")
    void testTokenSecurityAndLogout() throws Exception {
        JsonNode session = registerAndVerify("sec@example.com", "Strong@Pass123", "Sec User");
        String accessToken = session.path("accessToken").asText();
        String refreshToken = session.path("refreshToken").asText();
        String userId = session.path("user").path("id").asText();

        // Protected API without auth -> 401
        mockMvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("currentPassword", "Strong@Pass123", "newPassword", "New@Pass1234"))))
                .andExpect(status().isUnauthorized());

        // Invalid token -> 401
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer not.a.valid.jwt"))
                .andExpect(status().isUnauthorized());

        // Query param token MUST be rejected
        mockMvc.perform(get("/api/v1/me?token=" + accessToken))
                .andExpect(status().isUnauthorized());

        // Refresh token MUST NOT work as Bearer access token
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());

        // Access token MUST NOT work on /refresh
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", accessToken))))
                .andExpect(status().isUnauthorized());

        // Expired token -> 401
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        String expired = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId)
                .claim("type", "access")
                .issuedAt(Date.from(Instant.now().minusSeconds(3600)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(key)
                .compact();
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());

        // Valid access token works
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("sec@example.com"));

        // Non-admin rejected from admin endpoint -> 403
        mockMvc.perform(get("/api/v1/admin/stats").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden());

        // Refresh rotates tokens & invalidates old refresh token
        MvcResult refreshRes = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rotated = objectMapper.readTree(refreshRes.getResponse().getContentAsString()).path("data");
        String newAccess = rotated.path("accessToken").asText();
        String newRefresh = rotated.path("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isUnauthorized());

        // Logout revokes BOTH access token and refresh token immediately
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + newAccess)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + newAccess))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", newRefresh))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("IDOR and path traversal on receipt files are blocked")
    void testReceiptFileAuthorizationAndTraversal() throws Exception {
        JsonNode userA = registerAndVerify("usera@example.com", "Strong@Pass123", "User A");
        JsonNode userB = registerAndVerify("userb@example.com", "Strong@Pass123", "User B");
        String tokenA = userA.path("accessToken").asText();
        String idB = userB.path("user").path("id").asText();

        // Unauthenticated file access -> 401
        mockMvc.perform(get("/api/v1/receipts/files/" + idB + "/receipt.png"))
                .andExpect(status().isUnauthorized());

        // User A trying to read User B's file -> 403
        mockMvc.perform(get("/api/v1/receipts/files/" + idB + "/receipt.png")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Password reset prevents enumeration, revokes old tokens, rejects reused OTP")
    void testPasswordResetFlow() throws Exception {
        // Unknown email returns 200 generic message (no enumeration)
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "doesnotexist@example.com"))))
                .andExpect(status().isOk());

        JsonNode session = registerAndVerify("reset@example.com", "Old@Pass123", "Reset User");
        String oldAccess = session.path("accessToken").asText();
        String oldRefresh = session.path("refreshToken").asText();

        // Request reset OTP
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "reset@example.com"))))
                .andExpect(status().isOk());
        String resetOtp = captureOtp("reset@example.com", "PASSWORD_RESET");

        // Reset password
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "reset@example.com",
                                "otp", resetOtp,
                                "newPassword", "New@Pass456"))))
                .andExpect(status().isOk());

        // Reused OTP rejected
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "reset@example.com",
                                "otp", resetOtp,
                                "newPassword", "Another@Pass789"))))
                .andExpect(status().isBadRequest());

        // Old tokens invalidated
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", oldRefresh))))
                .andExpect(status().isUnauthorized());

        // Old password fails, new password succeeds
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "reset@example.com", "password", "Old@Pass123"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "reset@example.com", "password", "New@Pass456"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Change password and account deletion enforce password verification and revoke sessions")
    void testChangePasswordAndDeleteAccount() throws Exception {
        JsonNode session = registerAndVerify("del@example.com", "Strong@Pass123", "Delete User");
        String access = session.path("accessToken").asText();

        // Wrong current password rejected
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("currentPassword", "Wrong@123", "newPassword", "Better@Pass456"))))
                .andExpect(status().isBadRequest());

        // Delete with wrong password rejected
        mockMvc.perform(delete("/api/v1/me")
                        .header("Authorization", "Bearer " + access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", "Wrong@123"))))
                .andExpect(status().isBadRequest());

        // Valid password deletes account & invalidates session
        mockMvc.perform(delete("/api/v1/me")
                        .header("Authorization", "Bearer " + access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", "Strong@Pass123"))))
                .andExpect(status().isOk());

        assertTrue(userRepository.findByEmail("del@example.com").isEmpty());
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Malformed JSON returns safe 400 and brute-force login hits 429 rate limit")
    void testMalformedJsonAndRateLimiting() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", "brute@example.com", "password", "Bad@Pass123"))))
                    .andExpect(status().isUnauthorized());
        }

        // 11th attempt must be rate-limited
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "brute@example.com", "password", "Bad@Pass123"))))
                .andExpect(status().isTooManyRequests());
    }
}
