package kz.signtech.crm.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(@NotBlank String login, @NotBlank String password) {
    }

    public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, ManagerDto user) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128, message = "Пароль — от 8 символов") String newPassword) {
    }
}
