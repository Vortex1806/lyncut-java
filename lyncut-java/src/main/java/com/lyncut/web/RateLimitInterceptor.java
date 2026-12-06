package com.lyncut.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.HandlerInterceptor;

public class RateLimitInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimitInterceptor.class);

    private final FixedWindowRateLimiter limiter;
    private final Function<HttpServletRequest, String> keyFunction;

    public RateLimitInterceptor(FixedWindowRateLimiter limiter, Function<HttpServletRequest, String> keyFunction) {
        this.limiter = limiter;
        this.keyFunction = keyFunction;
    }

    public static String byIp(HttpServletRequest request) {
        return ClientIp.rateLimitKey(ClientIp.of(request));
    }

    /** Authenticated user id when present (set by AuthInterceptor), otherwise the client IP. */
    public static String byUserOrIp(HttpServletRequest request) {
        Object userId = request.getAttribute(AuthInterceptor.USER_ID_ATTRIBUTE);
        return userId instanceof String id ? "user:" + id : byIp(request);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        FixedWindowRateLimiter.Result result = limiter.hit(keyFunction.apply(request));

        // IETF draft-7 headers, same as express-rate-limit's standardHeaders: "draft-7".
        response.setHeader("RateLimit-Policy", limiter.limit() + ";w=" + limiter.windowSeconds());
        response.setHeader("RateLimit",
                "limit=" + result.limit() + ", remaining=" + result.remaining() + ", reset=" + result.resetSeconds());

        if (result.allowed()) {
            return true;
        }

        log.warn("Rate limit exceeded ip={} path={}", ClientIp.of(request), request.getRequestURI());
        response.setHeader("Retry-After", String.valueOf(result.resetSeconds()));
        response.setStatus(429);
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"error\":\"TOO_MANY_REQUESTS\",\"message\":\"Too many requests. Please try again later.\"}");
        return false;
    }
}
