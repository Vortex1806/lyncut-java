package com.lyncut.web;

import com.lyncut.auth.JwtService;
import com.lyncut.shared.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/** Requires a valid "Authorization: Bearer <jwt>" and exposes the user id to controllers. */
public class AuthInterceptor implements HandlerInterceptor {

    public static final String USER_ID_ATTRIBUTE = "lyncut.userId";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwt;

    public AuthInterceptor(JwtService jwt) {
        this.jwt = jwt;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String header = request.getHeader("Authorization");

        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new UnauthorizedException("Missing or malformed Authorization header");
        }

        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new UnauthorizedException("Missing bearer token");
        }

        request.setAttribute(USER_ID_ATTRIBUTE, jwt.verifyAccessToken(token));
        return true;
    }

    public static String userId(HttpServletRequest request) {
        Object id = request.getAttribute(USER_ID_ATTRIBUTE);
        if (id instanceof String userId) {
            return userId;
        }
        throw new UnauthorizedException();
    }
}
