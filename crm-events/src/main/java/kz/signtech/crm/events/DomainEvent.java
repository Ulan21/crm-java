package kz.signtech.crm.events;

/**
 * Событие предметной области, которое уходит в Kafka через outbox.
 * В сервисе-источнике публикуется обычным ApplicationEventPublisher внутри транзакции.
 */
public interface DomainEvent {

    /** К какой сущности относится: ORDER, LEAD. По нему выбирается топик. */
    String aggregateType();

    Long aggregateId();

    default String eventType() {
        return getClass().getSimpleName();
    }
}
