package kz.signtech.chat.alert;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import kz.signtech.chat.ChatProperties;
import kz.signtech.chat.channel.ChannelService;
import kz.signtech.chat.chat.Chat;
import kz.signtech.chat.chat.ChatRepository;
import kz.signtech.crm.events.ChatEvents.ChatUnanswered;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Раз в минуту: чаты, где последнее сообщение от клиента и ему не ответили 10 минут, — событие в Kafka
 * (notification-service шлёт уведомление). Правила как в CRM: не дольше суток (после — новое обращение),
 * без групп и сотрудников, закрытый и молчащий после закрытия чат не считается. Одно событие на ожидание:
 * отметка alerted_at снимается, когда клиенту ответили.
 */
@Component
class UnansweredWatcher {

    private final ChatRepository chats;
    private final ChannelService channels;
    private final ApplicationEventPublisher events;
    private final ChatProperties props;
    private final MeterRegistry metrics;
    private final Clock clock;

    UnansweredWatcher(ChatRepository chats, ChannelService channels, ApplicationEventPublisher events,
            ChatProperties props, MeterRegistry metrics, Clock clock) {
        this.chats = chats;
        this.channels = channels;
        this.events = events;
        this.props = props;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${chat.alerts.poll-interval:60s}")
    @Transactional
    public void check() {
        Instant now = Instant.now(clock);
        for (Chat c : chats.waitingForAnswer(now.minus(props.answerSla()),
                now.minus(Duration.ofHours(props.sessionHours())))) {
            if (props.isEmployee(c.getPhone()) || !channels.get(c.getChannelId()).isActive()) {
                continue;
            }
            c.alerted(now);
            events.publishEvent(new ChatUnanswered(c.getId(), c.getChannelId(), channels.get(c.getChannelId()).getName(),
                    c.getContactName(), c.getPhone(), c.getManagerId(), c.getManagerName(), c.getLastMessageAt()));
            metrics.counter("chat.unanswered").increment();
        }
    }
}
