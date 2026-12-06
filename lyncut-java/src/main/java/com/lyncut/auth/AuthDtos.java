package com.lyncut.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/** Request/response shapes. Responses are explicit allowlists: the password hash can never leak. */
public final class AuthDtos {

    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 128) String password) {

        // Trim + lowercase before validation runs, like the Zod transforms.
        public SignupRequest {
            name = name == null ? null : name.trim();
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {

        public LoginRequest {
            email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record RefreshRequest(@NotBlank @Size(max = 512) String refreshToken) {}

    public record UserView(String id, String name, String email) {}

    public record AuthResponse(UserView user, String accessToken, String refreshToken) {}

    public record RefreshResponse(String accessToken, String refreshToken) {}
}
