package kz.signtech.crm.notification;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Журнал обработанных событий: INSERT ... ON CONFLICT DO NOTHING — атомарная проверка «уже было?». */
@Component
class ProcessedEvents {

    private final JdbcTemplate jdbc;

    ProcessedEvents(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** true — событие новое и теперь отмечено; false — его уже обрабатывали. */
    boolean markProcessed(String consumer, UUID eventId) {
        return jdbc.update("""
                INSERT INTO processed_events (consumer, event_id) VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, consumer, eventId) == 1;
    }
}
