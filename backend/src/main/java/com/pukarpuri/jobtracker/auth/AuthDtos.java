package com.pukarpuri.jobtracker.auth;

import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request and response shapes for the /api/auth endpoints. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            // BCrypt only uses the first 72 bytes, so longer passwords are rejected rather than silently cut.
            @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String password,
            @NotBlank @Size(max = 100) String displayName
    ) {
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    public record UserResponse(Long id, String email, String displayName) {
        public static UserResponse from(AppUserPrincipal p) {
            return new UserResponse(p.id(), p.email(), p.displayName());
        }
    }

    /** GET /api/auth/me answers 200 either way, so the app can check sign-in state without an error. */
    public record SessionResponse(boolean authenticated, UserResponse user) {
    }
}
