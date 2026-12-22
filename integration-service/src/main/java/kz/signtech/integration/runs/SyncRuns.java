package kz.signtech.integration.runs;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Журнал запусков обмена. Один запуск одного вида за раз: если каталог ещё грузится,
 * второй запуск (по расписанию или кнопкой) не стартует — иначе двойная нагрузка на 1С.
 */
@Component
public class SyncRuns {

    private static final Logger log = LoggerFactory.getLogger(SyncRuns.class);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final Map<String, AtomicBoolean> running = new ConcurrentHashMap<>();

    public SyncRuns(JdbcTemplate jdbc, JsonMapper json, MeterRegistry metrics, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.metrics = metrics;
        this.clock = clock;
    }

    public record Run(long id, String kind, String trigger, Instant startedAt, Instant finishedAt, String status,
            String stats, String error) {
    }

    public static class AlreadyRunning extends RuntimeException {

        public AlreadyRunning(String kind) {
            super("Обмен " + kind + " уже идёт");
        }
    }

    /** Выполнить и записать результат. Ошибка тоже пишется в журнал и пробрасывается дальше. */
    public Map<String, Object> run(String kind, String trigger, Supplier<Map<String, Object>> work) {
        AtomicBoolean flag = running.computeIfAbsent(kind, k -> new AtomicBoolean());
        if (!flag.compareAndSet(false, true)) {
            throw new AlreadyRunning(kind);
        }
        Instant started = Instant.now(clock);
        Long id = jdbc.queryForObject("INSERT INTO sync_runs (kind, trigger, started_at, status) VALUES (?, ?, ?, 'RUNNING') RETURNING id",
                Long.class, kind, trigger, Timestamp.from(started));
        try {
            Map<String, Object> stats = work.get();
            jdbc.update("UPDATE sync_runs SET finished_at = ?, status = 'OK', stats = ?::jsonb WHERE id = ?",
                    Timestamp.from(Instant.now(clock)), json.writeValueAsString(stats), id);
            metrics.counter("integration.runs", "kind", kind, "status", "OK").increment();
            log.info("Обмен {} ({}): {}", kind, trigger, stats);
            return stats;
        } catch (RuntimeException e) {
            String msg = e.toString();
            jdbc.update("UPDATE sync_runs SET finished_at = ?, status = 'FAILED', error = ? WHERE id = ?",
                    Timestamp.from(Instant.now(clock)), msg.substring(0, Math.min(msg.length(), 2000)), id);
            metrics.counter("integration.runs", "kind", kind, "status", "FAILED").increment();
            log.warn("Обмен {} ({}) не удался: {}", kind, trigger, msg);
            throw e;
        } finally {
            flag.set(false);
        }
    }

    public List<Run> recent(int limit) {
        return jdbc.query("""
                SELECT id, kind, trigger, started_at, finished_at, status, stats::text, error
                FROM sync_runs ORDER BY id DESC LIMIT ?""", (rs, i) -> new Run(rs.getLong(1), rs.getString(2),
                rs.getString(3), rs.getTimestamp(4).toInstant(),
                rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7),
                rs.getString(8)), limit);
    }
}
