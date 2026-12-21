package kz.signtech.crm.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class OrderStatusTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
        "NEW, PROCESSING",
        "PROCESSING, AWAITING_PAYMENT",
        "AWAITING_PAYMENT, ASSEMBLING",
        "ASSEMBLING, SHIPPING",
        "ASSEMBLING, DONE",
        "SHIPPING, DONE",
        "SHIPPING, CANCELLED"
    })
    void allowedTransitions(OrderStatus from, OrderStatus to) {
        assertThat(from.canMoveTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} ↛ {1}")
    @CsvSource({
        "NEW, DONE",
        "NEW, SHIPPING",
        "SHIPPING, NEW",
        "DONE, CANCELLED",
        "CANCELLED, NEW"
    })
    void forbiddenTransitions(OrderStatus from, OrderStatus to) {
        assertThat(from.canMoveTo(to)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"DONE", "CANCELLED"})
    void finalStatusesAreDeadEnds(OrderStatus status) {
        assertThat(status.isFinal()).isTrue();
        assertThat(status.allowedNext()).isEmpty();
    }

    @Test
    void everyNonFinalStatusCanBeCancelled() {
        for (OrderStatus s : OrderStatus.values()) {
            if (!s.isFinal()) {
                assertThat(s.canMoveTo(OrderStatus.CANCELLED)).as(s.name()).isTrue();
            }
        }
    }

    @Test
    void itemsLockedFromAssembly() {
        assertThat(OrderStatus.AWAITING_PAYMENT.itemsEditable()).isTrue();
        assertThat(OrderStatus.ASSEMBLING.itemsEditable()).isFalse();
    }
}
