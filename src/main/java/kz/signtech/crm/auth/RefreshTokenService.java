package kz.signtech.crm.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.security.CrmSecurityProperties;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh-токены с ротацией: каждый refresh выдаёт новый токен, а старый отзывается.
 * Если кто-то предъявил уже отозванный токен — его украли (или он утёк из браузера),
 * поэтому отзываем всю цепочку, и войти заново придётся и вору, и владельцу.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository tokens;
    private final CrmSecurityProperties props;
    private final Clock clock;

    RefreshTokenService(RefreshTokenRepository tokens, CrmSecurityProperties props, Clock clock) {
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    /** Новый вход — новая цепочка. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Issued issue(Manager manager) {
        return issue(manager, UUID.randomUUID());
    }

    /** Обменять refresh-токен на новый. Возвращает владельца и новый токен. */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Rotated rotate(String rawToken) {
        Instant now = now();
        RefreshToken current = tokens.findForUpdate(hash(rawToken))
                .orElseThrow(() -> new BadCredentialsException("Сессия недействительна — войдите заново"));
        if (current.isRevoked()) {
            int revoked = tokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Повторное использование refresh-токена менеджера #{} — отозвано {} токенов цепочки",
                    current.getManager().getId(), revoked);
            throw new BadCredentialsException("Сессия недействительна — войдите заново");
        }
        if (!current.isUsable(now) || !current.getManager().isActive()) {
            throw new BadCredentialsException("Сессия истекла — войдите заново");
        }
        current.revoke(now);
        return new Rotated(current.getManager(), issue(current.getManager(), current.getFamilyId()));
    }

    /** Выход: отзываем цепочку этого устройства. Неизвестный токен — молча игнорируем. */
    @Transactional
    public void revoke(String rawToken) {
        tokens.findForUpdate(hash(rawToken)).ifPresent(t -> tokens.revokeFamily(t.getFamilyId(), now()));
    }

    /** Смена/сброс пароля, отключение учётки — выкидываем со всех устройств. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeAll(Long managerId) {
        tokens.revokeAllOf(managerId, now());
    }

    @Scheduled(cron = "0 15 4 * * *", zone = "Asia/Almaty")
    @SchedulerLock(name = "refresh-tokens-purge", lockAtMostFor = "PT10M")
    @Transactional
    public void purgeExpired() {
        int deleted = tokens.deleteExpired(now().minus(1, ChronoUnit.DAYS));
        if (deleted > 0) {
            log.info("Удалено просроченных refresh-токенов: {}", deleted);
        }
    }

    private Issued issue(Manager manager, UUID family) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = now();
        Instant expiresAt = now.plus(props.refreshTokenTtl());
        tokens.save(new RefreshToken(manager, hash(raw), family, now, expiresAt));
        return new Issued(raw, expiresAt);
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Issued(String value, Instant expiresAt) {
    }

    public record Rotated(Manager manager, Issued token) {
    }
}
