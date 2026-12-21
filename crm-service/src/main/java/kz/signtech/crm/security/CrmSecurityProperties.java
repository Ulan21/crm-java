package kz.signtech.crm.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("crm.security")
public record CrmSecurityProperties(
        @NotBlank String jwtSecret,
        /** Короткий access-токен: утёк — живёт минуты. */
        @NotNull Duration accessTokenTtl,
        /** Долгий refresh-токен: менеджеру не нужно входить каждое утро. */
        @NotNull Duration refreshTokenTtl,
        @NotBlank String webhookSecret,
        /** Токен для вызовов между сервисами (/internal/**). */
        @NotBlank String internalToken,
        @Positive int loginMaxAttempts,
        @NotNull Duration loginLockout) {
}
