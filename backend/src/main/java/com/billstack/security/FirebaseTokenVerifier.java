package com.billstack.security;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.UnauthorizedException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cryptographically verifies Firebase ID tokens (RS256) against Google's official
 * published X.509 certificates without requiring a service-account private key.
 * Spec: https://firebase.google.com/docs/auth/admin/verify-id-tokens#verify_id_tokens_using_a_third-party_jwt_library
 */
@Service
public class FirebaseTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(FirebaseTokenVerifier.class);
    private static final String GOOGLE_CERTS_URL =
            "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com";
    private static final Pattern MAX_AGE_PATTERN = Pattern.compile("max-age=(\\d+)");
    private static final long MIN_REFRESH_INTERVAL_SECONDS = 60L;
    private static final long CLOCK_SKEW_SECONDS = 60L;

    private final String projectId;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    private final Map<String, PublicKey> cachedKeys = new ConcurrentHashMap<>();
    private volatile Instant cacheExpiresAt = Instant.EPOCH;
    private volatile Instant lastFetchAt = Instant.EPOCH;

    public record VerifiedFirebaseUser(
            String uid,
            String email,
            boolean emailVerified,
            String name,
            String provider
    ) {}

    public FirebaseTokenVerifier(
            @Value("${billstack.firebase.project-id:}") String projectId,
            ObjectMapper objectMapper
    ) {
        this.projectId = projectId != null ? projectId.trim() : "";
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restTemplate = new RestTemplate(factory);
    }

    public boolean isConfigured() {
        return !projectId.isBlank();
    }

    public VerifiedFirebaseUser verifyIdToken(String idToken) {
        if (!isConfigured()) {
            throw new BadRequestException("Firebase Authentication is not configured on the server. Set FIREBASE_PROJECT_ID.");
        }
        return verifyIdTokenWithProject(idToken, this.projectId, null);
    }

    /**
     * Package/test-visible verification helper allowing tests to supply a local RSA key map.
     */
    VerifiedFirebaseUser verifyIdTokenWithProject(
            String idToken,
            String expectedProjectId,
            Map<String, PublicKey> overrideKeys
    ) {
        if (idToken == null || idToken.isBlank()) {
            throw new UnauthorizedException("Missing Firebase ID token.");
        }

        String[] parts = idToken.split("\\.");
        if (parts.length != 3) {
            throw new UnauthorizedException("Malformed Firebase ID token.");
        }

        Map<String, Object> header;
        try {
            byte[] headerBytes = Base64.getUrlDecoder().decode(parts[0]);
            header = objectMapper.readValue(headerBytes, new TypeReference<>() {});
        } catch (Exception ex) {
            throw new UnauthorizedException("Invalid Firebase token header.");
        }

        String alg = asString(header.get("alg"));
        String kid = asString(header.get("kid"));
        if (!"RS256".equals(alg) || kid == null || kid.isBlank()) {
            throw new UnauthorizedException("Unsupported Firebase token algorithm or missing key ID.");
        }

        PublicKey publicKey = overrideKeys != null ? overrideKeys.get(kid) : resolveGooglePublicKey(kid);
        if (publicKey == null) {
            throw new UnauthorizedException("Unable to verify Firebase token signing key.");
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Firebase ID token verification failed: {}", ex.getMessage());
            throw new UnauthorizedException("Invalid or expired Firebase authentication token.");
        }

        // Validate audience, issuer, subject, and timestamps strictly per Firebase spec
        String expectedIssuer = "https://securetoken.google.com/" + expectedProjectId;
        if (!expectedIssuer.equals(claims.getIssuer())) {
            throw new UnauthorizedException("Invalid Firebase token issuer.");
        }
        Set<String> audience = claims.getAudience();
        if (audience == null || !audience.contains(expectedProjectId)) {
            throw new UnauthorizedException("Invalid Firebase token audience.");
        }
        String uid = claims.getSubject();
        if (uid == null || uid.isBlank() || uid.length() > 128) {
            throw new UnauthorizedException("Invalid Firebase user identifier.");
        }

        Instant nowPlusSkew = Instant.now().plusSeconds(CLOCK_SKEW_SECONDS);
        if (claims.getIssuedAt() != null && claims.getIssuedAt().toInstant().isAfter(nowPlusSkew)) {
            throw new UnauthorizedException("Invalid Firebase token issue timestamp.");
        }
        Object authTimeObj = claims.get("auth_time");
        if (authTimeObj instanceof Number num) {
            if (Instant.ofEpochSecond(num.longValue()).isAfter(nowPlusSkew)) {
                throw new UnauthorizedException("Invalid Firebase authentication timestamp.");
            }
        }

        String email = asString(claims.get("email"));
        if (email == null || email.isBlank()) {
            throw new BadRequestException("Firebase account must include an email address.");
        }
        boolean emailVerified = Boolean.TRUE.equals(claims.get("email_verified"));
        String name = asString(claims.get("name"));

        String provider = "firebase";
        Object firebaseClaim = claims.get("firebase");
        if (firebaseClaim instanceof Map<?, ?> fbMap) {
            Object signInProvider = fbMap.get("sign_in_provider");
            if (signInProvider instanceof String sp && !sp.isBlank()) {
                provider = sp;
            }
        }

        return new VerifiedFirebaseUser(uid, email.toLowerCase().trim(), emailVerified, name, provider);
    }

    private PublicKey resolveGooglePublicKey(String kid) {
        Instant now = Instant.now();
        if (now.isAfter(cacheExpiresAt) || !cachedKeys.containsKey(kid)) {
            synchronized (this) {
                now = Instant.now();
                boolean cacheExpired = now.isAfter(cacheExpiresAt);
                boolean canRefreshForMissingKid = !cachedKeys.containsKey(kid)
                        && now.isAfter(lastFetchAt.plusSeconds(MIN_REFRESH_INTERVAL_SECONDS));
                if (cacheExpired || canRefreshForMissingKid) {
                    refreshGoogleCertificates();
                }
            }
        }
        return cachedKeys.get(kid);
    }

    private void refreshGoogleCertificates() {
        try {
            lastFetchAt = Instant.now();
            ResponseEntity<String> response = restTemplate.getForEntity(GOOGLE_CERTS_URL, String.class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("Failed to fetch Google Firebase public certificates: HTTP {}", response.getStatusCode());
                return;
            }

            Map<String, String> certMap = objectMapper.readValue(response.getBody(), new TypeReference<>() {});
            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
            Map<String, PublicKey> parsed = new HashMap<>();

            for (Map.Entry<String, String> entry : certMap.entrySet()) {
                try (ByteArrayInputStream is = new ByteArrayInputStream(entry.getValue().getBytes(StandardCharsets.UTF_8))) {
                    X509Certificate cert = (X509Certificate) certFactory.generateCertificate(is);
                    parsed.put(entry.getKey(), cert.getPublicKey());
                }
            }

            if (!parsed.isEmpty()) {
                cachedKeys.clear();
                cachedKeys.putAll(parsed);
                long maxAgeSeconds = parseMaxAge(response.getHeaders().getCacheControl());
                cacheExpiresAt = Instant.now().plusSeconds(maxAgeSeconds);
            }
        } catch (Exception ex) {
            log.warn("Error refreshing Google Firebase certificates: {}", ex.getMessage());
        }
    }

    private long parseMaxAge(String cacheControl) {
        if (cacheControl == null) return 3600L;
        Matcher matcher = MAX_AGE_PATTERN.matcher(cacheControl);
        if (matcher.find()) {
            try {
                return Math.max(300L, Math.min(86400L, Long.parseLong(matcher.group(1))));
            } catch (NumberFormatException ignored) {}
        }
        return 3600L;
    }

    private String asString(Object value) {
        return value instanceof String s ? s : null;
    }
}
