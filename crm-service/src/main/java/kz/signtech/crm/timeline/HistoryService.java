package kz.signtech.crm.timeline;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HistoryService {

    private static final int MAX_DETAILS = 1024;

    private final HistoryRepository repository;
    private final Clock clock;

    HistoryService(HistoryRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Пишется в той же транзакции, что и само изменение: откатилось изменение — откатилась и запись. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(EntityType type, Long entityId, Long actorId, String action, String details) {
        String safe = details != null && details.length() > MAX_DETAILS ? details.substring(0, MAX_DETAILS) : details;
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        repository.save(new HistoryEntry(type, entityId, actorId, action, safe, now));
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> list(EntityType type, Long entityId) {
        return repository.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(type, entityId);
    }
}
