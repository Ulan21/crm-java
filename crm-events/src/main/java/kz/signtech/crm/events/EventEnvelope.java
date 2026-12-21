package kz.signtech.crm.events;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Формат сообщения в Kafka. eventId — ключ идемпотентности для потребителей,
 * type — имя события (OrderCreated...), data — само событие.
 *
 * <p>Совместимость: новые поля в событиях только добавляем, старые не удаляем и не переименовываем —
 * потребители обновляются позже производителя.
 */
public record EventEnvelope(UUID eventId, String type, String aggregateType, Long aggregateId, Instant occurredAt,
        JsonNode data) {
}
