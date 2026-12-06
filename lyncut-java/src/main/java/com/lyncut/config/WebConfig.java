package com.lyncut.config;

import com.lyncut.auth.JwtService;
import com.lyncut.web.AuthInterceptor;
import com.lyncut.web.FixedWindowRateLimiter;
import com.lyncut.web.RateLimitInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Wires auth + rate limiting in front of the API routes (not used by the worker). */
@Configuration
@Profile("!worker")
public class WebConfig implements WebMvcConfigurer {

    private static final long WINDOW_MS = 60_000;

    private final LyncutProperties props;
    private final JwtService jwt;

    public WebConfig(LyncutProperties props, JwtService jwt) {
        this.props = props;
        this.jwt = jwt;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // One limiter instance shared by signup + login, like the shared authLimiter in Express.
        var authLimiter = new FixedWindowRateLimiter(props.rateLimit().authMax(), WINDOW_MS);
        var refreshLimiter = new FixedWindowRateLimiter(props.rateLimit().refreshMax(), WINDOW_MS);
        var apiLimiter = new FixedWindowRateLimiter(props.rateLimit().apiMax(), WINDOW_MS);

        registry.addInterceptor(new RateLimitInterceptor(authLimiter, RateLimitInterceptor::byIp))
                .addPathPatterns("/api/auth/signup", "/api/auth/login")
                .order(0);

        registry.addInterceptor(new RateLimitInterceptor(refreshLimiter, RateLimitInterceptor::byIp))
                .addPathPatterns("/api/auth/refresh")
                .order(1);

        // Auth first, then the per-user limiter (which keys on the authenticated user id).
        registry.addInterceptor(new AuthInterceptor(jwt))
                .addPathPatterns("/api/links/**")
                .order(2);

        registry.addInterceptor(new RateLimitInterceptor(apiLimiter, RateLimitInterceptor::byUserOrIp))
                .addPathPatterns("/api/links/**")
                .order(3);
    }
}
