package kz.signtech.chat.common;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Настройки чатов (ключ → значение), как таблица settings в CRM. */
@Component
public class Settings {

    private final JdbcTemplate jdbc;

    Settings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> get(String key) {
        return jdbc.queryForList("SELECT v FROM settings WHERE k = ?", String.class, key).stream().findFirst();
    }

    public void put(String key, String value) {
        jdbc.update("INSERT INTO settings (k, v) VALUES (?, ?) ON CONFLICT (k) DO UPDATE SET v = EXCLUDED.v",
                key, value);
    }
}
