package kz.signtech.crm.outbox;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Формат сообщения в Kafka. eventId — ключ идемпотентности для потребителей,
 * data — само событие (OrderCreated и т.п.).
 */
public record EventEnvelope(UUID eventId, String type, String aggregateType, Long aggregateId, Instant occurredAt,
        JsonNode data) {
}
