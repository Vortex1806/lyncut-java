package com.lyncut.auth;

import com.lyncut.auth.AuthDtos.AuthResponse;
import com.lyncut.auth.AuthDtos.RefreshResponse;
import com.lyncut.auth.AuthDtos.UserView;
import com.lyncut.shared.ConflictException;
import com.lyncut.shared.UnauthorizedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordService passwords;
    private final JwtService jwt;
    private final RefreshTokenService refreshTokens;

    /** Verified against when the email is unknown, so "no such user" costs the same time as "bad password". */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordService passwords, JwtService jwt,
                       RefreshTokenService refreshTokens) {
        this.users = users;
        this.passwords = passwords;
        this.jwt = jwt;
        this.refreshTokens = refreshTokens;
        this.dummyHash = passwords.hash("not-a-real-password");
    }

    public AuthResponse signup(String name, String email, String password) {
        if (users.findByEmail(email).isPresent()) {
            throw new ConflictException("Email already registered");
        }

        User user;
        try {
            user = users.saveAndFlush(new User(name, email, passwords.hash(password)));
        } catch (DataIntegrityViolationException e) {
            // Two signups racing past the check above: the unique index is the real arbiter.
            throw new ConflictException("Email already registered");
        }

        return issueTokens(user);
    }

    public AuthResponse login(String email, String password) {
        User user = users.findByEmail(email).orElse(null);

        if (user == null || !passwords.verify(password, user.getPasswordHash())) {
            // Hides whether the email exists (timing + identical response).
            passwords.verify(password, dummyHash);
            throw new UnauthorizedException("Invalid email or password");
        }

        return issueTokens(user);
    }

    public RefreshResponse refresh(String refreshToken) {
        RefreshTokenService.Rotated rotated = refreshTokens.rotate(refreshToken)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token."));

        return new RefreshResponse(jwt.signAccessToken(rotated.userId()), rotated.refreshToken());
    }

    public void logout(String refreshToken) {
        refreshTokens.revoke(refreshToken);
    }

    private AuthResponse issueTokens(User user) {
        return new AuthResponse(
                new UserView(user.getId(), user.getName(), user.getEmail()),
                jwt.signAccessToken(user.getId()),
                refreshTokens.issue(user.getId()));
    }
}
