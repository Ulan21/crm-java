package kz.signtech.crm.outbox;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** /actuator/health: если в outbox копятся тысячи событий — Kafka лежит или relay не работает. */
@Component
class OutboxHealthIndicator implements HealthIndicator {

    private static final long WARN_THRESHOLD = 1000;

    private final OutboxRepository outbox;

    OutboxHealthIndicator(OutboxRepository outbox) {
        this.outbox = outbox;
    }

    @Override
    public Health health() {
        long pending = outbox.countPending();
        Health.Builder builder = pending > WARN_THRESHOLD ? Health.status("BACKLOG") : Health.up();
        return builder.withDetail("pending", pending).build();
    }
}
