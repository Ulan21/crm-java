package kz.signtech.crm.auth;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import kz.signtech.crm.security.CrmSecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Защита от перебора паролей: после N неудачных попыток логин блокируется на время.
 *
 * <ul>
 *   <li>Счётчик в Redis — общий для всех экземпляров приложения (в памяти процесса перебор обходился бы
 *       простым попаданием на другой экземпляр за балансировщиком).</li>
 *   <li>INCR + PEXPIRE + установка блокировки — одним Lua-скриптом, атомарно: не бывает ключа без TTL.</li>
 *   <li>Считаем по логину, а не по IP — менеджеры филиала выходят в интернет через один NAT.</li>
 *   <li>Если Redis недоступен — пропускаем (fail-open): CRM без входа хуже, чем CRM без антиперебора.</li>
 * </ul>
 */
@Component
class LoginThrottle {

    private static final Logger log = LoggerFactory.getLogger(LoginThrottle.class);

    private static final RedisScript<Long> FAIL = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            if count >= tonumber(ARGV[2]) then redis.call('SET', KEYS[2], '1', 'PX', ARGV[1]) end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final int maxAttempts;
    private final Duration lockout;

    LoginThrottle(StringRedisTemplate redis, CrmSecurityProperties props) {
        this.redis = redis;
        this.maxAttempts = props.loginMaxAttempts();
        this.lockout = props.loginLockout();
    }

    /** Сколько ещё ждать, если логин заблокирован; ноль — можно пробовать. */
    Duration retryAfter(String login) {
        try {
            Long ms = redis.getExpire(lockKey(login), java.util.concurrent.TimeUnit.MILLISECONDS);
            return ms == null || ms <= 0 ? Duration.ZERO : Duration.ofMillis(ms);
        } catch (DataAccessException e) {
            log.warn("Redis недоступен, проверка блокировки входа пропущена: {}", e.getMessage());
            return Duration.ZERO;
        }
    }

    void failed(String login) {
        try {
            redis.execute(FAIL, List.of(counterKey(login), lockKey(login)),
                    String.valueOf(lockout.toMillis()), String.valueOf(maxAttempts));
        } catch (DataAccessException e) {
            log.warn("Redis недоступен, неудачная попытка входа не учтена: {}", e.getMessage());
        }
    }

    void succeeded(String login) {
        try {
            redis.delete(List.of(counterKey(login), lockKey(login)));
        } catch (DataAccessException e) {
            log.warn("Redis недоступен: {}", e.getMessage());
        }
    }

    private static String counterKey(String login) {
        return "crm:login:fails:" + normalize(login);
    }

    private static String lockKey(String login) {
        return "crm:login:lock:" + normalize(login);
    }

    private static String normalize(String login) {
        return login.trim().toLowerCase(Locale.ROOT);
    }
}
