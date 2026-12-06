package com.lyncut.links;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lyncut.shared.ConflictException;
import com.lyncut.shared.ValidationException;
import java.time.Duration;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * "Idempotency-Key" support for POST /api/links. The first request atomically claims the key
 * (SET NX), later ones either replay the stored response or get a 409 while it is in flight.
 * Keys are scoped per user, and failed requests release the key so a retry can succeed.
 */
@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private static final String IN_FLIGHT = "in-flight";
    private static final Duration IN_FLIGHT_TTL = Duration.ofSeconds(60);
    private static final Duration RESPONSE_TTL = Duration.ofHours(24);
    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,128}$");

    public sealed interface Outcome permits Proceed, Replay {}

    /** This request owns the key; call complete() or release() when done. */
    public record Proceed(String storeKey) implements Outcome {}

    /** The same key already finished: return this response as is. */
    public record Replay(int statusCode, JsonNode body) implements Outcome {}

    record Stored(int statusCode, JsonNode body) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;

    public IdempotencyService(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    public Outcome begin(String userId, String key) {
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw new ValidationException("Invalid Idempotency-Key.");
        }

        String storeKey = "idem:" + userId + ":" + key;
        Boolean claimed = redis.opsForValue().setIfAbsent(storeKey, IN_FLIGHT, IN_FLIGHT_TTL);
        if (Boolean.TRUE.equals(claimed)) {
            return new Proceed(storeKey);
        }

        String existing = redis.opsForValue().get(storeKey);
        if (IN_FLIGHT.equals(existing)) {
            throw new ConflictException("A request with this idempotency key is already processing.");
        }
        if (existing != null) {
            try {
                Stored stored = mapper.readValue(existing, Stored.class);
                return new Replay(stored.statusCode(), stored.body());
            } catch (Exception e) {
                log.error("Corrupt idempotency record key={}", storeKey, e);
            }
        }
        throw new ConflictException("Unable to resolve this idempotency key. Please retry.");
    }

    public void complete(String storeKey, int statusCode, Object body) {
        try {
            String json = mapper.writeValueAsString(new Stored(statusCode, mapper.valueToTree(body)));
            redis.opsForValue().set(storeKey, json, RESPONSE_TTL);
        } catch (Exception e) {
            log.error("Failed to store idempotent response key={}", storeKey, e);
        }
    }

    public void release(String storeKey) {
        try {
            redis.delete(storeKey);
        } catch (Exception e) {
            log.error("Failed to release idempotency key={}", storeKey, e);
        }
    }
}
