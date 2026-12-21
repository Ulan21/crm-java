package kz.signtech.crm.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import kz.signtech.crm.security.CrmSecurityProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Защита от перебора паролей: после N неудачных попыток логин блокируется на время.
 * Считаем по логину, а не по IP — менеджеры филиала сидят за одним NAT.
 * Хранится в памяти процесса; при нескольких экземплярах приложения счётчик нужно вынести в Redis.
 */
@Component
class LoginThrottle {

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final Duration lockout;
    private final Clock clock;

    LoginThrottle(CrmSecurityProperties props, Clock clock) {
        this.maxAttempts = props.loginMaxAttempts();
        this.lockout = props.loginLockout();
        this.clock = clock;
    }

    /** Сколько ещё ждать, если логин заблокирован; ноль — можно пробовать. */
    Duration retryAfter(String login) {
        Attempts a = attempts.get(key(login));
        if (a == null || a.lockedUntil == null) {
            return Duration.ZERO;
        }
        Duration left = Duration.between(Instant.now(clock), a.lockedUntil);
        return left.isNegative() ? Duration.ZERO : left;
    }

    void failed(String login) {
        Instant now = Instant.now(clock);
        attempts.compute(key(login), (k, a) -> {
            if (a == null || a.windowStart.plus(lockout).isBefore(now)) {
                a = new Attempts(now);
            }
            a.count++;
            if (a.count >= maxAttempts) {
                a.lockedUntil = now.plus(lockout);
            }
            return a;
        });
    }

    void succeeded(String login) {
        attempts.remove(key(login));
    }

    @Scheduled(fixedDelay = 600_000)
    void cleanup() {
        Instant now = Instant.now(clock);
        attempts.entrySet().removeIf(e -> e.getValue().windowStart.plus(lockout.multipliedBy(2)).isBefore(now));
    }

    private static String key(String login) {
        return login.trim().toLowerCase(Locale.ROOT);
    }

    private static final class Attempts {
        final Instant windowStart;
        int count;
        Instant lockedUntil;

        Attempts(Instant windowStart) {
            this.windowStart = windowStart;
        }
    }
}
