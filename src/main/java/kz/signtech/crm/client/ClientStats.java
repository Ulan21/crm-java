package kz.signtech.crm.client;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Сводка по заказам клиента. Считает модуль заказов (реализация в order),
 * чтобы модуль клиентов не зависел от него напрямую.
 */
public interface ClientStats {

    Summary summary(long clientId);

    record Summary(long ordersCount, BigDecimal doneTotal, Instant lastOrderAt) {
    }
}
