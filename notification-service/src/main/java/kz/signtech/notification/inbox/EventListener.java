package kz.signtech.notification.inbox;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import kz.signtech.crm.events.ChatEvents.ChatUnanswered;
import kz.signtech.crm.events.EventEnvelope;
import kz.signtech.crm.events.LeadEvents.LeadCreated;
import kz.signtech.crm.events.OrderEvents.OrderAssigned;
import kz.signtech.crm.events.OrderEvents.OrderCreated;
import kz.signtech.crm.events.OrderEvents.OrderStatusChanged;
import kz.signtech.crm.events.Topics;
import kz.signtech.notification.crm.ManagerDirectory;
import kz.signtech.notification.delivery.Notifier;
import kz.signtech.notification.history.NotificationRecord;
import kz.signtech.notification.history.NotificationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Потребитель событий CRM: превращает их в уведомления менеджерам.
 *
 * <p>Идемпотентность: отметка «обработано», отправка и запись в журнал — в одной транзакции БД.
 * Упала отправка — отметка откатится, и Kafka доставит событие снова. Пришёл дубль — отметка уже есть, пропускаем.
 */
@Component
class EventListener {

    private static final Logger log = LoggerFactory.getLogger(EventListener.class);

    /** Новые поля в событиях не должны ломать старого потребителя. */
    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final ProcessedEvents processed;
    private final Notifier notifier;
    private final ManagerDirectory managers;
    private final NotificationRepository history;
    private final MeterRegistry metrics;

    EventListener(ProcessedEvents processed, Notifier notifier, ManagerDirectory managers,
            NotificationRepository history, MeterRegistry metrics) {
        this.processed = processed;
        this.notifier = notifier;
        this.managers = managers;
        this.history = history;
        this.metrics = metrics;
    }

    @KafkaListener(topics = {Topics.ORDERS, Topics.LEADS, Topics.CHATS})
    @Transactional
    public void on(String message) {
        EventEnvelope event = json.readValue(message, EventEnvelope.class);
        if (event.eventId() == null || event.type() == null || event.data() == null) {
            throw new IllegalArgumentException("Сообщение без eventId/type/data");
        }
        if (!processed.markProcessed(event.eventId())) {
            log.debug("Событие {} уже обработано — пропускаем", event.eventId());
            metrics.counter("notifications.duplicates").increment();
            return;
        }
        Optional<String> text = render(event);
        if (text.isPresent()) {
            notifier.send(text.get());
            history.save(new NotificationRecord(event.eventId(), event.type(), notifier.channel(), text.get(),
                    Instant.now()));
            metrics.counter("notifications.sent", "type", event.type(), "channel", notifier.channel()).increment();
        }
    }

    private Optional<String> render(EventEnvelope e) {
        return switch (e.type()) {
            case "OrderCreated" -> {
                var d = json.treeToValue(e.data(), OrderCreated.class);
                yield Optional.of("Новый заказ %s на %s ₸ — %s%s".formatted(d.number(), money(d.total()),
                        branch(d.branchName()), d.fromIntegration() ? " (с сайта)" : ""));
            }
            case "OrderStatusChanged" -> {
                var d = json.treeToValue(e.data(), OrderStatusChanged.class);
                yield "CANCELLED".equals(d.to()) ? Optional.of("Заказ %s отменён".formatted(d.number()))
                        : Optional.empty();
            }
            case "OrderAssigned" -> {
                var d = json.treeToValue(e.data(), OrderAssigned.class);
                if (d.managerId() == null) {
                    yield Optional.empty();
                }
                String who = managers.nameOf(d.managerId()).orElse("менеджер #" + d.managerId());
                yield Optional.of("Заказ %s назначен: %s".formatted(d.number(), who));
            }
            case "LeadCreated" -> {
                var d = json.treeToValue(e.data(), LeadCreated.class);
                yield Optional.of("Новая заявка — %s: %s%s".formatted(branch(d.branchName()),
                        d.name() == null ? "без имени" : d.name(),
                        d.productName() == null ? "" : ", " + d.productName()));
            }
            case "ChatUnanswered" -> {
                var d = json.treeToValue(e.data(), ChatUnanswered.class);
                String client = d.contactName() == null || d.contactName().isBlank()
                        ? phone(d.phone()) : d.contactName() + " (" + phone(d.phone()) + ")";
                yield Optional.of("Клиенту не ответили 10 минут: %s — %s, канал «%s»".formatted(client,
                        d.managerName() == null ? "ответственный не назначен" : d.managerName(), d.channelName()));
            }
            // незнакомое событие (CRM добавила новый тип) — не ошибка, просто не уведомляем
            default -> Optional.empty();
        };
    }

    private static String branch(String name) {
        return name == null ? "без филиала" : name;
    }

    private static String phone(String p) {
        return p != null && p.length() == 11
                ? "+%s %s %s-%s-%s".formatted(p.charAt(0), p.substring(1, 4), p.substring(4, 7), p.substring(7, 9),
                        p.substring(9))
                : (p == null ? "без номера" : p);
    }

    private static String money(BigDecimal value) {
        var symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", symbols).format(value);
    }
}
