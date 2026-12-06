package com.lyncut.auth;

import com.lyncut.config.LyncutProperties;
import com.lyncut.shared.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/** 15-minute HS256 access tokens. Issuer, audience, expiry and algorithm are all verified. */
@Service
public class JwtService {

    public static final String ISSUER = "lyncut";
    public static final String AUDIENCE = "lyncut-api";
    public static final long ACCESS_TOKEN_TTL_SECONDS = 15 * 60;

    private final SecretKey key;

    public JwtService(LyncutProperties props) {
        // Same as jsonwebtoken: the secret string's UTF-8 bytes are the HMAC key.
        this.key = Keys.hmacShaKeyFor(props.jwtSecret().getBytes(StandardCharsets.UTF_8));
    }

    public String signAccessToken(String userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId)
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ACCESS_TOKEN_TTL_SECONDS)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** Returns the user id (subject), or throws UnauthorizedException. */
    public String verifyAccessToken(String token) {
        try {
            Jws<Claims> jws = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(ISSUER)
                    .requireAudience(AUDIENCE)
                    .build()
                    .parseSignedClaims(token);

            // Pin the algorithm explicitly (defence against algorithm confusion).
            if (!"HS256".equals(jws.getHeader().getAlgorithm())) {
                throw new UnauthorizedException("Invalid or expired access token");
            }

            String subject = jws.getPayload().getSubject();
            if (subject == null || subject.isBlank()) {
                throw new UnauthorizedException("Invalid or expired access token");
            }
            return subject;
        } catch (JwtException | IllegalArgumentException e) {
            throw new UnauthorizedException("Invalid or expired access token");
        }
    }
}
