package kz.signtech.chat.outbox;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import kz.signtech.crm.events.DomainEvent;
import kz.signtech.crm.events.EventEnvelope;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Перехватывает доменные события и кладёт их в outbox. Слушатель синхронный и работает
 * в транзакции бизнес-операции (MANDATORY): либо сохранится и заказ, и событие, либо ничего.
 */
@Component
class OutboxWriter {

    private final OutboxRepository outbox;
    private final JsonMapper json;
    private final Clock clock;

    OutboxWriter(OutboxRepository outbox, JsonMapper json, Clock clock) {
        this.outbox = outbox;
        this.json = json;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void on(DomainEvent event) {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        var envelope = new EventEnvelope(eventId, event.eventType(), event.aggregateType(), event.aggregateId(), now,
                json.valueToTree(event));
        outbox.save(new OutboxEvent(eventId, event.aggregateType(), event.aggregateId(), event.eventType(),
                json.writeValueAsString(envelope), now));
    }
}
