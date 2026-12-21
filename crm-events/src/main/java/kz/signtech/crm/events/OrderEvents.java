package kz.signtech.crm.events;

import java.math.BigDecimal;

/**
 * События заказа. Статусы передаются строками, а не enum'ом сервиса заказов:
 * потребитель не должен падать, если в CRM появится новый статус.
 * Название филиала и имя менеджера кладём прямо в событие (event-carried state transfer),
 * чтобы потребителю не нужно было ходить за ними в CRM.
 */
public final class OrderEvents {

    public static final String AGGREGATE = "ORDER";

    private OrderEvents() {
    }

    public record OrderCreated(Long orderId, String number, Long branchId, String branchName, BigDecimal total,
            String source, boolean fromIntegration) implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return orderId;
        }
    }

    /** total добавлен позже — поле только добавили, старые потребители его просто игнорируют. */
    public record OrderStatusChanged(Long orderId, String number, String from, String to, Long actorId,
            BigDecimal total, String branchName) implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return orderId;
        }
    }

    public record OrderAssigned(Long orderId, String number, Long managerId, Long actorId) implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return orderId;
        }
    }
}
