package kz.signtech.crm.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import kz.signtech.crm.notification.Notifier;

/** Подменяет Telegram в тестах: запоминает тексты; сообщение со словом POISON всегда падает. */
public class RecordingNotifier implements Notifier {

    private final List<String> sent = new CopyOnWriteArrayList<>();

    @Override
    public void send(String text) {
        if (text.contains("POISON")) {
            throw new IllegalStateException("Telegram недоступен");
        }
        sent.add(text);
    }

    public List<String> sent() {
        return sent;
    }

    public void clear() {
        sent.clear();
    }
}
