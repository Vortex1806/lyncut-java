package com.lyncut.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * Opaque refresh tokens. Redis stores only SHA-256 hashes, and each state change
 * is one atomic Lua script, so a rotated token can never be used twice.
 */
@Service
public class RefreshTokenService {

    private static final long TTL_SECONDS = 7L * 24 * 60 * 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final DefaultRedisScript<Long> ISSUE = new DefaultRedisScript<>("""
            redis.call("SET", KEYS[1], ARGV[1], "EX", ARGV[3])
            redis.call("SADD", KEYS[2], ARGV[2])
            redis.call("EXPIRE", KEYS[2], ARGV[3])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<String> ROTATE = new DefaultRedisScript<>("""
            local userId = redis.call("GET", KEYS[1])
            if not userId then return false end

            local setKey = "auth:user-sessions:" .. userId

            redis.call("DEL", KEYS[1])
            redis.call("SREM", setKey, ARGV[2])
            redis.call("SET", KEYS[2], userId, "EX", ARGV[1])
            redis.call("SADD", setKey, ARGV[3])
            redis.call("EXPIRE", setKey, ARGV[1])

            return userId
            """, String.class);

    private static final DefaultRedisScript<Long> REVOKE = new DefaultRedisScript<>("""
            local userId = redis.call("GET", KEYS[1])
            if not userId then return 0 end

            redis.call("DEL", KEYS[1])
            redis.call("SREM", "auth:user-sessions:" .. userId, ARGV[1])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> REVOKE_ALL = new DefaultRedisScript<>("""
            local hashes = redis.call("SMEMBERS", KEYS[1])

            for _, tokenHash in ipairs(hashes) do
              redis.call("DEL", ARGV[1] .. tokenHash)
            end

            redis.call("DEL", KEYS[1])
            return #hashes
            """, Long.class);

    public record Rotated(String userId, String refreshToken) {}

    private final StringRedisTemplate redis;

    public RefreshTokenService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String issue(String userId) {
        String token = newToken();
        String tokenHash = hash(token);
        redis.execute(ISSUE,
                List.of(refreshKey(tokenHash), sessionsKey(userId)),
                userId, tokenHash, String.valueOf(TTL_SECONDS));
        return token;
    }

    /** Swaps the old token for a new one. Empty if the old token is unknown, expired or already used. */
    public Optional<Rotated> rotate(String oldToken) {
        String newToken = newToken();
        String oldHash = hash(oldToken);
        String newHash = hash(newToken);

        String userId = redis.execute(ROTATE,
                List.of(refreshKey(oldHash), refreshKey(newHash)),
                String.valueOf(TTL_SECONDS), oldHash, newHash);

        return userId == null ? Optional.empty() : Optional.of(new Rotated(userId, newToken));
    }

    public void revoke(String token) {
        String tokenHash = hash(token);
        redis.execute(REVOKE, List.of(refreshKey(tokenHash)), tokenHash);
    }

    public void revokeAll(String userId) {
        redis.execute(REVOKE_ALL, List.of(sessionsKey(userId)), "auth:refresh:");
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 is guaranteed by every JVM
        }
    }

    private static String refreshKey(String tokenHash) {
        return "auth:refresh:" + tokenHash;
    }

    private static String sessionsKey(String userId) {
        return "auth:user-sessions:" + userId;
    }
}
