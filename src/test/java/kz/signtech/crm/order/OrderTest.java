package kz.signtech.crm.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderTest {

    private Order order;

    @BeforeEach
    void setUp() {
        order = new Order("ST-1", SalesChannel.SITE, new Client("Ерлан", "77771234567"), null);
    }

    @Test
    void totalIsSumOfLines() {
        order.replaceItems(List.of(item("12500", "4"), item("2000", "1"), item("99.99", "0.5")));

        assertThat(order.getTotal()).isEqualByComparingTo("52050.00");
        assertThat(order.getItems()).extracting(OrderItem::getPosition).containsExactly(1, 2, 3);
    }

    @Test
    void cannotFinishUnpaidOrder() {
        moveToAssembling();

        assertThatThrownBy(() -> order.changeStatus(OrderStatus.DONE))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("not_paid");

        order.markPaid(true);
        order.changeStatus(OrderStatus.DONE);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.DONE);
    }

    @Test
    void itemsAreLockedAfterAssemblyStarts() {
        moveToAssembling();

        assertThatThrownBy(() -> order.replaceItems(List.of(item("1", "1"))))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("items_locked");
    }

    @Test
    void emptyOrderCannotGoToWork() {
        assertThatThrownBy(() -> order.changeStatus(OrderStatus.PROCESSING))
                .extracting("code").isEqualTo("empty_order");
        // а отменить пустой заказ можно
        order.changeStatus(OrderStatus.CANCELLED);
    }

    @Test
    void deliveryNeedsAddress() {
        assertThatThrownBy(() -> order.updateDelivery(DeliveryType.COURIER, " ", null))
                .extracting("code").isEqualTo("address_required");
        order.updateDelivery(DeliveryType.PICKUP, null, null);
    }

    @Test
    void deletedOrderIsReadOnly() {
        order.replaceItems(List.of(item("100", "1")));
        order.softDelete(Instant.now());

        assertThatThrownBy(() -> order.changeStatus(OrderStatus.PROCESSING))
                .extracting("code").isEqualTo("order_deleted");

        order.restore();
        order.changeStatus(OrderStatus.PROCESSING);
    }

    private void moveToAssembling() {
        order.replaceItems(List.of(item("100", "1")));
        order.changeStatus(OrderStatus.PROCESSING);
        order.changeStatus(OrderStatus.ASSEMBLING);
    }

    private static OrderItem item(String price, String qty) {
        return new OrderItem(null, "Позиция", new BigDecimal(price), new BigDecimal(qty));
    }
}
