package com.lyncut.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lyncut.config.LyncutProperties;
import com.lyncut.shared.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    static final String SECRET = "test-secret-at-least-32-characters-long!!";
    private final JwtService jwt = new JwtService(
            new LyncutProperties(SECRET, true, 0, "", new LyncutProperties.RateLimit(5, 3, 60), ""));

    private static SecretKey key(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static String token(String secret, String issuer, String audience, Instant expires) {
        return Jwts.builder()
                .subject("u")
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(new Date())
                .expiration(Date.from(expires))
                .signWith(key(secret), Jwts.SIG.HS256)
                .compact();
    }

    @Test
    void roundTripsTheUserId() {
        assertThat(jwt.verifyAccessToken(jwt.signAccessToken("user-123"))).isEqualTo("user-123");
    }

    @Test
    void expiresInFifteenMinutes() {
        Claims claims = Jwts.parser().verifyWith(key(SECRET)).build()
                .parseSignedClaims(jwt.signAccessToken("u")).getPayload();
        long seconds = (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000;
        assertThat(seconds).isEqualTo(900);
    }

    @Test
    void rejectsATokenSignedWithADifferentSecret() {
        String forged = token("an-entirely-different-secret-value-x", "lyncut", "lyncut-api",
                Instant.now().plusSeconds(900));
        assertThatThrownBy(() -> jwt.verifyAccessToken(forged)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsWrongIssuerOrAudience() {
        String wrongAud = token(SECRET, "lyncut", "someone-else", Instant.now().plusSeconds(900));
        String wrongIss = token(SECRET, "someone-else", "lyncut-api", Instant.now().plusSeconds(900));
        assertThatThrownBy(() -> jwt.verifyAccessToken(wrongAud)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> jwt.verifyAccessToken(wrongIss)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsAnExpiredToken() {
        String expired = token(SECRET, "lyncut", "lyncut-api", Instant.now().minusSeconds(60));
        assertThatThrownBy(() -> jwt.verifyAccessToken(expired)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsTheAlgNoneAttack() {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String body = b64.encodeToString(("{\"sub\":\"attacker\",\"iss\":\"lyncut\",\"aud\":\"lyncut-api\",\"exp\":"
                + (Instant.now().getEpochSecond() + 900) + "}").getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> jwt.verifyAccessToken(header + "." + body + "."))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsJunk() {
        assertThatThrownBy(() -> jwt.verifyAccessToken("")).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> jwt.verifyAccessToken("a.b.c")).isInstanceOf(UnauthorizedException.class);
    }
}
