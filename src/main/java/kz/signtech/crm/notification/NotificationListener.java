package kz.signtech.crm.notification;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Optional;
import kz.signtech.crm.branch.BranchDto;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.outbox.EventEnvelope;
import kz.signtech.crm.outbox.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Потребитель событий: превращает их в уведомления менеджерам.
 *
 * <p>Идемпотентность: отметка «обработано» и отправка — в одной транзакции БД. Если отправка упала,
 * отметка откатится и Kafka доставит событие снова. Если событие пришло повторно (relay отправил дважды),
 * отметка уже есть — пропускаем.
 */
@Component
class NotificationListener {

    static final String CONSUMER = "crm-notifications";

    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);

    private final ProcessedEvents processed;
    private final Notifier notifier;
    private final BranchService branches;
    private final JsonMapper json;

    NotificationListener(ProcessedEvents processed, Notifier notifier, BranchService branches, JsonMapper json) {
        this.processed = processed;
        this.notifier = notifier;
        this.branches = branches;
        this.json = json;
    }

    @KafkaListener(topics = {Topics.ORDERS, Topics.LEADS}, groupId = CONSUMER)
    @Transactional
    public void on(String message) {
        EventEnvelope event = json.readValue(message, EventEnvelope.class);
        if (event.eventId() == null || event.type() == null) {
            throw new IllegalArgumentException("Сообщение без eventId/type: " + message);
        }
        if (!processed.markProcessed(CONSUMER, event.eventId())) {
            log.debug("Событие {} уже обработано — пропускаем", event.eventId());
            return;
        }
        render(event).ifPresent(notifier::send);
    }

    private Optional<String> render(EventEnvelope e) {
        JsonNode d = e.data();
        return switch (e.type()) {
            case "OrderCreated" -> Optional.of("Новый заказ %s на %s ₸ — %s%s".formatted(
                    d.path("number").asString(), money(d.path("total").decimalValue()),
                    branch(d.path("branchId")), d.path("fromIntegration").asBoolean() ? " (с сайта)" : ""));
            case "OrderStatusChanged" -> "CANCELLED".equals(d.path("to").asString())
                    ? Optional.of("Заказ %s отменён".formatted(d.path("number").asString()))
                    : Optional.empty();
            case "OrderAssigned" -> d.path("managerId").isNull() || d.path("managerId").isMissingNode()
                    ? Optional.empty()
                    : Optional.of("Заказ %s назначен менеджеру #%d".formatted(
                            d.path("number").asString(), d.path("managerId").asLong()));
            case "LeadCreated" -> Optional.of("Новая заявка — %s: %s%s".formatted(
                    branch(d.path("branchId")),
                    d.path("name").isNull() ? "без имени" : d.path("name").asString(),
                    d.path("productName").isNull() ? "" : ", " + d.path("productName").asString()));
            default -> Optional.empty();
        };
    }

    private String branch(JsonNode id) {
        if (id.isNull() || id.isMissingNode()) {
            return "без филиала";
        }
        return branches.list().stream()
                .filter(b -> b.id().equals(id.asLong()))
                .map(BranchDto::name)
                .findFirst()
                .orElse("филиал #" + id.asLong());
    }

    private static String money(BigDecimal value) {
        var symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", symbols).format(value);
    }
}
