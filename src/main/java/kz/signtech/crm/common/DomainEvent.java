package kz.signtech.crm.common;

/**
 * Событие предметной области, которое должно уйти наружу (в Kafka) через outbox.
 * Публикуется обычным ApplicationEventPublisher внутри транзакции.
 */
public interface DomainEvent {

    /** К какой сущности относится: ORDER, LEAD. По нему выбирается топик. */
    String aggregateType();

    Long aggregateId();

    default String eventType() {
        return getClass().getSimpleName();
    }
}
