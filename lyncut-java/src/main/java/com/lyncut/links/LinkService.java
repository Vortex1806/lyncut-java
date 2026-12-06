package com.lyncut.links;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lyncut.shared.ConflictException;
import com.lyncut.shared.NotFoundException;
import com.lyncut.shared.ValidationException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class LinkService {

    private static final Logger log = LoggerFactory.getLogger(LinkService.class);

    private static final String NOT_FOUND_SENTINEL = "__NOT_FOUND__";
    private static final Duration REDIRECT_CACHE_TTL = Duration.ofSeconds(300);
    private static final Duration NEGATIVE_CACHE_TTL = Duration.ofSeconds(60);
    private static final int MAX_GENERATION_ATTEMPTS = 5;
    private static final int MAX_PAGE_SIZE = 100;

    /** Same JSON the TS version cached: {"targetUrl": "...", "isActive": true}. */
    record CacheEntry(String targetUrl, @JsonProperty("isActive") boolean isActive) {}

    public record LinkPage(List<Link> items, String nextCursor) {}

    private final LinkRepository links;
    private final UrlSafety urlSafety;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;

    public LinkService(LinkRepository links, UrlSafety urlSafety, StringRedisTemplate redis, ObjectMapper mapper) {
        this.links = links;
        this.urlSafety = urlSafety;
        this.redis = redis;
        this.mapper = mapper;
    }

    // ---- writes ------------------------------------------------------------------------------

    // Deliberately NOT @Transactional: each attempt must be its own transaction, because a
    // unique violation poisons the surrounding one and would break the retry loop.
    public Link create(String userId, String targetUrlInput, String customCode) {
        String targetUrl = UrlSafety.normalize(urlSafety.validate(targetUrlInput));

        // A custom code is never silently replaced; the unique index decides (check-then-insert would race).
        if (customCode != null) {
            String shortCode = ShortCodes.validateCustom(customCode);
            try {
                Link link = links.saveAndFlush(new Link(userId, shortCode, targetUrl));
                invalidateCache(shortCode);
                return link;
            } catch (DataIntegrityViolationException e) {
                if (isUniqueViolation(e)) {
                    throw new ConflictException("This short code is already taken.");
                }
                throw e;
            }
        }

        for (int attempt = 1; attempt <= MAX_GENERATION_ATTEMPTS; attempt++) {
            String shortCode = ShortCodes.generate();
            try {
                Link link = links.saveAndFlush(new Link(userId, shortCode, targetUrl));
                invalidateCache(shortCode);
                return link;
            } catch (DataIntegrityViolationException e) {
                if (!isUniqueViolation(e)) {
                    throw e;
                }
                // collision: try another code
            }
        }
        throw new ConflictException("Could not generate a unique short code. Please try again.");
    }

    public Link update(String userId, String shortCode, String targetUrlInput) {
        // Validated before the ownership check, like the TS version.
        String targetUrl = UrlSafety.normalize(urlSafety.validate(targetUrlInput));

        int rows = links.updateTargetUrl(userId, shortCode, targetUrl, now());
        if (rows == 0) {
            throw new NotFoundException("Link not found.");
        }
        invalidateCache(shortCode);
        return links.findByUserIdAndShortCode(userId, shortCode)
                .orElseThrow(() -> new NotFoundException("Link not found."));
    }

    public Link setActive(String userId, String shortCode, boolean active) {
        int rows = links.updateActive(userId, shortCode, active, now());
        if (rows == 0) {
            throw new NotFoundException("Link not found.");
        }
        invalidateCache(shortCode);
        return links.findByUserIdAndShortCode(userId, shortCode)
                .orElseThrow(() -> new NotFoundException("Link not found."));
    }

    public void delete(String userId, String shortCode) {
        if (links.deleteOwned(userId, shortCode) == 0) {
            throw new NotFoundException("Link not found.");
        }
        invalidateCache(shortCode);
    }

    // ---- reads -------------------------------------------------------------------------------

    /** Keyset pagination: newest first, cursor = id of the last item of the previous page. */
    public LinkPage list(String userId, int limit, String cursor) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new ValidationException("Limit must be between 1 and 100.");
        }
        if (cursor != null && cursor.isBlank()) {
            throw new ValidationException("Cursor cannot be empty.");
        }

        PageRequest page = PageRequest.of(0, limit + 1);
        List<Link> rows;
        if (cursor == null) {
            rows = links.firstPage(userId, page);
        } else {
            Link anchor = links.findById(cursor)
                    .filter(l -> l.getUserId().equals(userId))
                    .orElseThrow(() -> new ValidationException("Invalid cursor."));
            rows = links.pageAfter(userId, anchor.getCreatedAt(), anchor.getId(), page);
        }

        boolean hasMore = rows.size() > limit;
        List<Link> items = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore ? items.get(items.size() - 1).getId() : null;
        return new LinkPage(List.copyOf(items), nextCursor);
    }

    /**
     * Hot path. Cache-aside with negative caching:
     * Redis hit -> done; miss -> Postgres -> populate. Redis failures degrade to Postgres.
     * Throws NotFoundException for unknown AND disabled links.
     */
    public String getRedirectTarget(String shortCode) {
        String cacheKey = cacheKey(shortCode);

        String cached = null;
        try {
            cached = redis.opsForValue().get(cacheKey);
        } catch (Exception e) {
            log.warn("Redis lookup failed shortCode={}", shortCode, e);
        }

        if (cached != null) {
            if (NOT_FOUND_SENTINEL.equals(cached)) {
                throw new NotFoundException("Link not found.");
            }
            try {
                CacheEntry entry = mapper.readValue(cached, CacheEntry.class);
                if (entry.targetUrl() != null) {
                    if (!entry.isActive()) {
                        throw new NotFoundException("Link not found.");
                    }
                    return entry.targetUrl();
                }
            } catch (NotFoundException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Invalid redirect cache entry shortCode={}", shortCode, e);
            }
        }

        Optional<LinkRepository.RedirectView> found = links.findRedirectByShortCode(shortCode);

        if (found.isEmpty()) {
            try {
                redis.opsForValue().set(cacheKey, NOT_FOUND_SENTINEL, NEGATIVE_CACHE_TTL);
            } catch (Exception e) {
                log.warn("Failed to cache missing link shortCode={}", shortCode, e);
            }
            throw new NotFoundException("Link not found.");
        }

        LinkRepository.RedirectView link = found.get();
        try {
            redis.opsForValue().set(cacheKey,
                    mapper.writeValueAsString(new CacheEntry(link.getTargetUrl(), link.isActive())),
                    REDIRECT_CACHE_TTL);
        } catch (Exception e) {
            log.warn("Redis cache population failed shortCode={}", shortCode, e);
        }

        if (!link.isActive()) {
            throw new NotFoundException("Link not found.");
        }
        return link.getTargetUrl();
    }

    // ---- helpers -----------------------------------------------------------------------------

    private static String cacheKey(String shortCode) {
        return "link:" + shortCode;
    }

    /** Write-time invalidation: a disabled/changed/deleted link must stop redirecting immediately. */
    private void invalidateCache(String shortCode) {
        try {
            redis.delete(cacheKey(shortCode));
        } catch (Exception e) {
            log.warn("Failed to invalidate redirect cache shortCode={}", shortCode, e);
        }
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    /** SQLSTATE 23505 = unique_violation. The only unique column besides the id is short_code. */
    private static boolean isUniqueViolation(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
