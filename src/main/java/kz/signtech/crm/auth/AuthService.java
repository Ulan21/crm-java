package kz.signtech.crm.auth;

import java.time.Clock;
import java.time.Instant;
import kz.signtech.crm.auth.AuthDtos.LoginResponse;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;
import kz.signtech.crm.manager.ManagerRepository;
import kz.signtech.crm.manager.ManagerService;
import kz.signtech.crm.security.TokenService;
import kz.signtech.crm.security.TokenService.IssuedToken;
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
    private final TokenService tokens;
    private final Clock clock;

    public AuthService(ManagerRepository managers, ManagerService managerService, PasswordEncoder passwordEncoder,
            TokenService tokens, Clock clock) {
        this.managers = managers;
        this.managerService = managerService;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    @Transactional
    public LoginResponse login(String login, String password) {
        Manager m = managers.findByLoginIgnoreCase(login.trim()).orElse(null);
        boolean ok = passwordEncoder.matches(password, m == null ? dummyHash : m.getPasswordHash());
        if (m == null || !ok || !m.isActive()) {
            throw new BadCredentialsException("Неверный логин или пароль");
        }
        m.touch(Instant.now(clock));
        IssuedToken token = tokens.issue(m);
        return new LoginResponse(token.value(), "Bearer", token.expiresAt(), ManagerDto.of(m));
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
    }
}
