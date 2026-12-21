package kz.signtech.crm.order;

/** Доменные события заказа. Публикуются внутри транзакции, обрабатываются после коммита. */
public final class OrderEvents {

    private OrderEvents() {
    }

    public record OrderCreated(Long orderId, String number, Long branchId, boolean fromIntegration) {
    }

    public record OrderStatusChanged(Long orderId, String number, OrderStatus from, OrderStatus to, Long actorId) {
    }

    public record OrderAssigned(Long orderId, String number, Long managerId, Long actorId) {
    }
}
