package kz.signtech.crm.security;

import kz.signtech.crm.manager.ManagerRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Токен живёт 12 часов, а сотрудника могут уволить посреди смены.
 * Поэтому при каждом запросе проверяем, что учётка ещё активна (один запрос по первичному ключу).
 */
class ActiveManagerValidator implements OAuth2TokenValidator<Jwt> {

    private final ManagerRepository managers;

    ActiveManagerValidator(ManagerRepository managers) {
        this.managers = managers;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        boolean active;
        try {
            active = managers.findById(Long.valueOf(jwt.getSubject())).map(m -> m.isActive()).orElse(false);
        } catch (NumberFormatException e) {
            active = false;
        }
        return active
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Учётная запись отключена", null));
    }
}
