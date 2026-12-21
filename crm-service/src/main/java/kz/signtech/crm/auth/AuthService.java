package kz.signtech.crm.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import kz.signtech.crm.auth.AuthDtos.TokenResponse;
import kz.signtech.crm.auth.RefreshTokenService.Issued;
import kz.signtech.crm.auth.RefreshTokenService.Rotated;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.manager.CredentialsRevoked;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;
import kz.signtech.crm.manager.ManagerRepository;
import kz.signtech.crm.manager.ManagerService;
import kz.signtech.crm.security.TokenService;
import kz.signtech.crm.security.TokenService.IssuedToken;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** Хэш-заглушка: проверяем пароль даже для несуществующего логина, чтобы время ответа не выдавало, есть ли логин. */
    private final String dummyHash;

    private final ManagerRepository managers;
    private final ManagerService managerService;
    private final PasswordEncoder passwordEncoder;
    private final TokenService accessTokens;
    private final RefreshTokenService refreshTokens;
    private final LoginThrottle throttle;
    private final Clock clock;
    private final MeterRegistry metrics;

    public AuthService(ManagerRepository managers, ManagerService managerService, PasswordEncoder passwordEncoder,
            TokenService accessTokens, RefreshTokenService refreshTokens, LoginThrottle throttle, Clock clock,
            MeterRegistry metrics) {
        this.managers = managers;
        this.managerService = managerService;
        this.passwordEncoder = passwordEncoder;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.clock = clock;
        this.metrics = metrics;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public TokenResponse login(String login, String password) {
        Duration wait = throttle.retryAfter(login);
        if (!wait.isZero()) {
            loginResult("throttled");
            throw new TooManyAttemptsException(wait);
        }
        Manager m = managers.findByLoginIgnoreCase(login.trim()).orElse(null);
        boolean ok = passwordEncoder.matches(password, m == null ? dummyHash : m.getPasswordHash());
        if (m == null || !ok || !m.isActive()) {
            throttle.failed(login);
            loginResult("failure");
            throw new BadCredentialsException("Неверный логин или пароль");
        }
        throttle.succeeded(login);
        loginResult("success");
        m.touch(Instant.now(clock));
        return tokens(m, refreshTokens.issue(m));
    }

    /** Обмен refresh-токена на новую пару. Старый refresh больше не работает. */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public TokenResponse refresh(String refreshToken) {
        Rotated rotated = refreshTokens.rotate(refreshToken);
        rotated.manager().touch(Instant.now(clock));
        return tokens(rotated.manager(), rotated.token());
    }

    public void logout(String refreshToken) {
        refreshTokens.revoke(refreshToken);
    }

    @Transactional(readOnly = true)
    public ManagerDto me(Long id) {
        return ManagerDto.of(managerService.get(id));
    }

    @Transactional
    public void changePassword(Long id, String currentPassword, String newPassword) {
        Manager m = managerService.get(id);
        if (!passwordEncoder.matches(currentPassword, m.getPasswordHash())) {
            throw new BusinessException("wrong_password", "Текущий пароль указан неверно");
        }
        m.changePassword(passwordEncoder.encode(newPassword));
        refreshTokens.revokeAll(id);
    }

    /** Сброс пароля или отключение из раздела «Менеджеры» — закрываем все сессии сотрудника. */
    @EventListener
    void onCredentialsRevoked(CredentialsRevoked e) {
        refreshTokens.revokeAll(e.managerId());
    }

    /** Всплеск failure на дашборде = кто-то подбирает пароли. */
    private void loginResult(String result) {
        metrics.counter("crm.auth.login", "result", result).increment();
    }

    private TokenResponse tokens(Manager m, Issued refresh) {
        IssuedToken access = accessTokens.issue(m);
        return new TokenResponse(access.value(), "Bearer", access.expiresAt(), refresh.value(), refresh.expiresAt(),
                ManagerDto.of(m));
    }
}
