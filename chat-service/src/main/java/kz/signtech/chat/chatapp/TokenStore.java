package kz.signtech.chat.chatapp;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Токены API ChatApp в базе: accessToken живёт сутки, refreshToken — 14 дней, а новых токенов
 * ChatApp выдаёт не больше 100 в сутки. Держим между рестартами, чтобы деплой не тратил лимит.
 */
@Component
class TokenStore {

    private static final String PROVIDER = "chatapp";

    private final JdbcTemplate jdbc;

    TokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Tokens> load() {
        return jdbc.query("SELECT access_token, access_until, refresh_token, refresh_until FROM provider_tokens "
                + "WHERE provider = ?", (rs, i) -> new Tokens(rs.getString(1), rs.getTimestamp(2).toInstant(),
                rs.getString(3), rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()), PROVIDER)
                .stream().findFirst();
    }

    void save(Tokens t) {
        jdbc.update("""
                INSERT INTO provider_tokens (provider, access_token, access_until, refresh_token, refresh_until)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (provider) DO UPDATE SET access_token = EXCLUDED.access_token,
                    access_until = EXCLUDED.access_until,
                    refresh_token = COALESCE(EXCLUDED.refresh_token, provider_tokens.refresh_token),
                    refresh_until = COALESCE(EXCLUDED.refresh_until, provider_tokens.refresh_until)
                """, PROVIDER, t.access(), Timestamp.from(t.accessUntil()), t.refresh(),
                t.refreshUntil() == null ? null : Timestamp.from(t.refreshUntil()));
    }

    record Tokens(String access, Instant accessUntil, String refresh, Instant refreshUntil) {
    }
}
