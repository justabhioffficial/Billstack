package com.billstack;

import com.billstack.repository.OtpVerificationRepository;
import com.billstack.repository.RefreshTokenRepository;
import com.billstack.repository.SubscriptionRepository;
import com.billstack.repository.UserRepository;
import com.billstack.security.FirebaseTokenVerifier;
import com.billstack.security.RateLimitService;
import com.billstack.security.TokenRevocationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FirebaseAuthIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private SubscriptionRepository subscriptionRepository;
    @Autowired private OtpVerificationRepository otpVerificationRepository;
    @Autowired private RateLimitService rateLimitService;
    @Autowired private TokenRevocationService tokenRevocationService;

    @MockBean
    private FirebaseTokenVerifier firebaseTokenVerifier;

    @BeforeEach
    void setUp() {
        rateLimitService.reset();
        tokenRevocationService.clearAll();
        refreshTokenRepository.deleteAll();
        subscriptionRepository.deleteAll();
        otpVerificationRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("POST /api/v1/auth/firebase rejects unverified Firebase emails")
    void testRejectUnverifiedFirebaseEmail() throws Exception {
        when(firebaseTokenVerifier.verifyIdToken("unverified-token"))
                .thenReturn(new FirebaseTokenVerifier.VerifiedFirebaseUser(
                        "fb-uid-1", "pending.fb@example.com", false, "Pending User", "password"));

        mockMvc.perform(post("/api/v1/auth/firebase")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idToken", "unverified-token"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        assertTrue(userRepository.findByEmail("pending.fb@example.com").isEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/auth/firebase provisions verified user and reuses existing account")
    void testProvisionAndReuseVerifiedFirebaseUser() throws Exception {
        when(firebaseTokenVerifier.verifyIdToken("verified-token"))
                .thenReturn(new FirebaseTokenVerifier.VerifiedFirebaseUser(
                        "fb-uid-2", "fb.user@example.com", true, "Firebase User", "google.com"));

        MvcResult first = mockMvc.perform(post("/api/v1/auth/firebase")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "idToken", "verified-token",
                                "businessType", "Designer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.email").value("fb.user@example.com"))
                .andExpect(jsonPath("$.data.user.emailVerified").value(true))
                .andReturn();

        JsonNode data = objectMapper.readTree(first.getResponse().getContentAsString()).path("data");
        String userId = data.path("user").path("id").asText();
        String accessToken = data.path("accessToken").asText();

        assertEquals(1, userRepository.count());
        assertEquals(1, subscriptionRepository.count());

        // Access protected endpoint with issued BillStack JWT
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userId));

        // Second sign-in reuses exact same user record
        mockMvc.perform(post("/api/v1/auth/firebase")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idToken", "verified-token"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId));

        assertEquals(1, userRepository.count());
    }
}
