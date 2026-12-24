package com.billstack.security;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks revoked JWT token IDs and per-user token invalidation timestamps
 * so logout, password change, password reset, and account deletion immediately
 * invalidate previously issued access tokens.
 */
@Service
public class TokenRevocationService {

    private final Map<String, Instant> revokedTokenIds = new ConcurrentHashMap<>();
    private final Map<String, Instant> userInvalidatedBefore = new ConcurrentHashMap<>();

    public void revokeToken(String tokenId, Instant expiresAt) {
        if (tokenId == null || tokenId.isBlank()) return;
        Instant expiry = expiresAt != null ? expiresAt : Instant.now().plusSeconds(86400);
        revokedTokenIds.put(tokenId, expiry);
        cleanupIfLarge();
    }

    public void revokeAllForUser(String userId) {
        if (userId == null || userId.isBlank()) return;
        // Subtract 1ms? No: add nothing; compare strictly using <= so tokens issued in same instant/before are rejected.
        userInvalidatedBefore.put(userId, Instant.now());
        cleanupIfLarge();
    }

    public boolean isRevoked(String userId, String tokenId, Instant issuedAt) {
        if (tokenId != null) {
            Instant expiry = revokedTokenIds.get(tokenId);
            if (expiry != null) {
                if (expiry.isAfter(Instant.now())) {
                    return true;
                }
                revokedTokenIds.remove(tokenId);
            }
        }
        if (userId != null) {
            Instant invalidatedAt = userInvalidatedBefore.get(userId);
            if (invalidatedAt != null) {
                if (issuedAt == null || !issuedAt.isAfter(invalidatedAt)) {
                    return true;
                }
            }
        }
        return false;
    }

    public void clearAll() {
        revokedTokenIds.clear();
        userInvalidatedBefore.clear();
    }

    private void cleanupIfLarge() {
        if (revokedTokenIds.size() < 5000) return;
        Instant now = Instant.now();
        Iterator<Map.Entry<String, Instant>> it = revokedTokenIds.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().isBefore(now)) {
                it.remove();
            }
        }
    }
}
