package com.lyncut.web;

import com.lyncut.config.LyncutProperties;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * Lets the separately hosted frontend (Vercel) call the API straight from the browser.
 * Runs before everything else so preflights are answered without touching auth or rate limits,
 * and so error responses (413, 429) still carry CORS headers the browser can read.
 */
@Configuration
public class CorsConfig {

    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilter(LyncutProperties props) {
        List<String> origins = Arrays.stream(props.corsOrigins().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        CorsConfiguration cfg = new CorsConfiguration();
        if (!origins.isEmpty()) {
            // Patterns allow "https://*.vercel.app" for preview deployments.
            cfg.setAllowedOriginPatterns(origins);
            cfg.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
            cfg.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
            cfg.setExposedHeaders(List.of("Retry-After", "Idempotent-Replay"));
            cfg.setAllowCredentials(false); // tokens travel in headers, never cookies
            cfg.setMaxAge(86_400L);
        }

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Only the JSON API; /:code redirects are plain navigations and need no CORS.
        source.registerCorsConfiguration("/api/**", cfg);
        source.registerCorsConfiguration("/healthz", cfg);

        FilterRegistrationBean<CorsFilter> bean = new FilterRegistrationBean<>(new CorsFilter(source));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }
}
