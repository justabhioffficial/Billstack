package com.billstack.security;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.UnauthorizedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FirebaseTokenVerifierTest {

    private static final String PROJECT_ID = "billstack-test-proj";
    private static final String KID = "test-kid-1";

    private static KeyPair keyPair;
    private static Map<String, PublicKey> keyMap;
    private static FirebaseTokenVerifier verifier;

    @BeforeAll
    static void init() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        keyPair = gen.generateKeyPair();
        keyMap = Map.of(KID, keyPair.getPublic());
        verifier = new FirebaseTokenVerifier(PROJECT_ID, new ObjectMapper());
    }

    private String buildToken(String kid, String issuer, String audience, String subject, String email, boolean verified, Instant exp, Instant iat) {
        return Jwts.builder()
                .header().keyId(kid).and()
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(subject)
                .claim("email", email)
                .claim("email_verified", verified)
                .claim("name", "Firebase Tester")
                .claim("auth_time", iat.getEpochSecond())
                .claim("firebase", Map.of("sign_in_provider", "password"))
                .issuedAt(Date.from(iat))
                .expiration(Date.from(exp))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();
    }

    @Test
    @DisplayName("Valid RS256 Firebase ID token verifies and extracts user claims")
    void testValidToken() {
        Instant now = Instant.now();
        String token = buildToken(KID, "https://securetoken.google.com/" + PROJECT_ID, PROJECT_ID,
                "uid-123", "User@Example.com", true, now.plusSeconds(3600), now.minusSeconds(10));

        var user = verifier.verifyIdTokenWithProject(token, PROJECT_ID, keyMap);
        assertEquals("uid-123", user.uid());
        assertEquals("user@example.com", user.email());
        assertTrue(user.emailVerified());
        assertEquals("Firebase Tester", user.name());
        assertEquals("password", user.provider());
    }

    @Test
    @DisplayName("Expired Firebase token is rejected")
    void testExpiredToken() {
        Instant now = Instant.now();
        String token = buildToken(KID, "https://securetoken.google.com/" + PROJECT_ID, PROJECT_ID,
                "uid-123", "user@example.com", true, now.minusSeconds(300), now.minusSeconds(3600));

        assertThrows(UnauthorizedException.class,
                () -> verifier.verifyIdTokenWithProject(token, PROJECT_ID, keyMap));
    }

    @Test
    @DisplayName("Wrong audience or issuer is rejected")
    void testWrongAudienceOrIssuer() {
        Instant now = Instant.now();
        String wrongAud = buildToken(KID, "https://securetoken.google.com/" + PROJECT_ID, "other-project",
                "uid-123", "user@example.com", true, now.plusSeconds(3600), now.minusSeconds(10));
        String wrongIss = buildToken(KID, "https://securetoken.google.com/other-project", PROJECT_ID,
                "uid-123", "user@example.com", true, now.plusSeconds(3600), now.minusSeconds(10));

        assertThrows(UnauthorizedException.class,
                () -> verifier.verifyIdTokenWithProject(wrongAud, PROJECT_ID, keyMap));
        assertThrows(UnauthorizedException.class,
                () -> verifier.verifyIdTokenWithProject(wrongIss, PROJECT_ID, keyMap));
    }

    @Test
    @DisplayName("HS256 algorithm confusion and unknown kid are rejected")
    void testAlgorithmConfusionAndUnknownKid() {
        String hs256Token = Jwts.builder()
                .header().keyId(KID).and()
                .issuer("https://securetoken.google.com/" + PROJECT_ID)
                .audience().add(PROJECT_ID).and()
                .subject("uid-123")
                .claim("email", "user@example.com")
                .claim("email_verified", true)
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor("super-secret-symmetric-key-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThrows(UnauthorizedException.class,
                () -> verifier.verifyIdTokenWithProject(hs256Token, PROJECT_ID, keyMap));

        Instant now = Instant.now();
        String unknownKid = buildToken("unknown-kid", "https://securetoken.google.com/" + PROJECT_ID, PROJECT_ID,
                "uid-123", "user@example.com", true, now.plusSeconds(3600), now.minusSeconds(10));
        assertThrows(UnauthorizedException.class,
                () -> verifier.verifyIdTokenWithProject(unknownKid, PROJECT_ID, keyMap));
    }

    @Test
    @DisplayName("Missing email is rejected and unverified email flag is preserved")
    void testMissingEmailAndUnverifiedFlag() {
        Instant now = Instant.now();
        String noEmail = buildToken(KID, "https://securetoken.google.com/" + PROJECT_ID, PROJECT_ID,
                "uid-123", "", true, now.plusSeconds(3600), now.minusSeconds(10));
        assertThrows(BadRequestException.class,
                () -> verifier.verifyIdTokenWithProject(noEmail, PROJECT_ID, keyMap));

        String unverified = buildToken(KID, "https://securetoken.google.com/" + PROJECT_ID, PROJECT_ID,
                "uid-123", "pending@example.com", false, now.plusSeconds(3600), now.minusSeconds(10));
        var user = verifier.verifyIdTokenWithProject(unverified, PROJECT_ID, keyMap);
        assertFalse(user.emailVerified());
    }
}
