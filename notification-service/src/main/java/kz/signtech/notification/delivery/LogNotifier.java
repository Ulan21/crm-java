package kz.signtech.notification.delivery;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Заглушка, когда Telegram не настроен (локальный запуск). */
class LogNotifier implements Notifier {

    private static final Logger log = LoggerFactory.getLogger(LogNotifier.class);

    @Override
    public String channel() {
        return "LOG";
    }

    @Override
    public void send(String text) {
        log.info("Уведомление: {}", text);
    }
}
