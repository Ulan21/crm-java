package kz.signtech.crm.notification;

/** Канал доставки уведомлений менеджерам. */
public interface Notifier {

    void send(String text);
}
