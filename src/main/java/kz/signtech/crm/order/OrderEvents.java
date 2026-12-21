package kz.signtech.crm.order;

import java.math.BigDecimal;
import kz.signtech.crm.common.DomainEvent;

/** Доменные события заказа. Уходят в Kafka (топик crm.order-events) через outbox. */
public final class OrderEvents {

    public static final String AGGREGATE = "ORDER";

    private OrderEvents() {
    }

    public record OrderCreated(Long orderId, String number, Long branchId, BigDecimal total, String source,
            boolean fromIntegration) implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return orderId;
        }
    }

    public record OrderStatusChanged(Long orderId, String number, OrderStatus from, OrderStatus to, Long actorId)
            implements DomainEvent {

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
