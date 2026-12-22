package kz.signtech.crm.events;

import java.time.Instant;

/**
 * События чат-сервиса. Канал — числом (id канала ChatApp), чтобы новая линия не ломала потребителей.
 */
public final class ChatEvents {

    public static final String AGGREGATE = "CHAT";

    private ChatEvents() {
    }

    /**
     * Клиенту не ответили 10 минут (SLA отдела продаж). Одно событие на одно ожидание:
     * клиент дописал, пока ждёт, — нового события нет; ответили и он снова написал — будет.
     * managerId — ответственный по чату, null — чат никому не назначен.
     */
    public record ChatUnanswered(Long chatId, Long channelId, String channelName, String contactName, String phone,
            Long managerId, String managerName, Instant waitingSince) implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return chatId;
        }
    }
}
