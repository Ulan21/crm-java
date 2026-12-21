package kz.signtech.notification.delivery;

/** Канал доставки уведомлений менеджерам. */
public interface Notifier {

    /** Название канала для журнала: TELEGRAM, LOG. */
    String channel();

    void send(String text);
}
