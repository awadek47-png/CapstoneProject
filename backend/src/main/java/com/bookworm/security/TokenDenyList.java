package com.bookworm.security;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Logout support. Tokens are stateless JWTs; {@code POST /auth/logout} adds the token id (jti) to this in-memory
 * deny-list until the token would have expired anyway. Known limitation: the list is per instance and lost on
 * restart (acceptable for this demo; use a shared store such as Redis or a DB table for multiple instances).
 */
@Component
public class TokenDenyList {

    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public void revoke(String jti, Instant expiresAt) {
        Instant now = Instant.now();
        revoked.entrySet().removeIf(e -> e.getValue().isBefore(now));
        revoked.put(jti, expiresAt);
    }

    public boolean isRevoked(String jti) {
        return revoked.containsKey(jti);
    }
}
