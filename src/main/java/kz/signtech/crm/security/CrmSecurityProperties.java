package kz.signtech.crm.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("crm.security")
public record CrmSecurityProperties(@NotBlank String jwtSecret, @NotNull Duration tokenTtl, @NotBlank String webhookSecret) {
}
