package kz.signtech.crm.order;

import kz.signtech.crm.order.OrderEvents.OrderAssigned;
import kz.signtech.crm.order.OrderEvents.OrderCreated;
import kz.signtech.crm.order.OrderEvents.OrderStatusChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Уведомления о заказах. Срабатывают только ПОСЛЕ коммита: если транзакция откатилась,
 * менеджеру не придёт уведомление о заказе, которого нет. Выполняются асинхронно,
 * чтобы медленный внешний сервис (Telegram, WhatsApp) не тормозил ответ API.
 * Сейчас пишут в лог — точка подключения реального канала.
 */
@Component
class OrderNotifications {

    private static final Logger log = LoggerFactory.getLogger(OrderNotifications.class);

    @Async
    @TransactionalEventListener
    void onCreated(OrderCreated e) {
        log.info("Новый заказ {} (филиал {}, из интеграции: {})", e.number(), e.branchId(), e.fromIntegration());
    }

    @Async
    @TransactionalEventListener
    void onStatusChanged(OrderStatusChanged e) {
        log.info("Заказ {}: {} → {}", e.number(), e.from(), e.to());
    }

    @Async
    @TransactionalEventListener
    void onAssigned(OrderAssigned e) {
        log.info("Заказ {} назначен менеджеру #{}", e.number(), e.managerId());
    }
}
