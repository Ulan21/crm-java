package kz.signtech.chat.chatapp;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import kz.signtech.chat.ChatProperties;
import kz.signtech.chat.chat.Chat;
import kz.signtech.chat.chat.ChatRepository;
import kz.signtech.chat.chat.Message;
import kz.signtech.chat.chat.MessageRepository;
import kz.signtech.chat.chat.MessageStatus;
import kz.signtech.chat.chatapp.MessageSender.PermanentFailure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Очередь исходящих (messages.status = PENDING). В боевой CRM ответ уходит в ChatApp прямо в запросе
 * менеджера — здесь он отвязан: менеджер сразу видит сообщение, а сбой ChatApp даёт повтор, а не ошибку.
 *
 * <p>Строки берутся FOR UPDATE SKIP LOCKED, экземпляров сервиса может быть несколько.
 * Гарантия — «хотя бы один раз»: упали после ответа ChatApp, но до коммита — сообщение уйдёт повторно.
 */
@Component
class OutboundSender {

    private static final Logger log = LoggerFactory.getLogger(OutboundSender.class);

    private final MessageRepository messages;
    private final ChatRepository chats;
    private final MessageSender sender;
    private final TransactionTemplate tx;
    private final ChatProperties props;
    private final MeterRegistry metrics;
    private final Clock clock;

    OutboundSender(MessageRepository messages, ChatRepository chats, MessageSender sender, TransactionTemplate tx,
            ChatProperties props, MeterRegistry metrics, Clock clock) {
        this.messages = messages;
        this.chats = chats;
        this.sender = sender;
        this.tx = tx;
        this.props = props;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${chat.outbound.poll-interval:1s}")
    public void sendDue() {
        tx.executeWithoutResult(status -> {
            Instant now = Instant.now(clock);
            for (Message m : messages.lockDue(now, props.outbound().batchSize())) {
                Chat chat = chats.findById(m.getChatId()).orElseThrow();
                deliver(m, chat, now);
            }
        });
    }

    private void deliver(Message m, Chat chat, Instant now) {
        try {
            String id = sender.sendText(chat.getExtChatId(), m.getText());
            // Вебхук о нашем же сообщении мог прийти раньше ответа API и записаться отдельной строкой.
            // Оставляем нашу (с автором), его статус переносим, дубль удаляем.
            MessageStatus known = messages.findByExternalId(id).map(dup -> {
                MessageStatus s = dup.getStatus();
                messages.delete(dup);
                messages.flush();
                return s;
            }).orElse(null);
            m.sent(id, known);
            metrics.counter("chat.outbound.sent").increment();
        } catch (PermanentFailure e) {
            m.failed(e.getMessage());
            metrics.counter("chat.outbound.failed").increment();
            log.warn("Сообщение #{} не отправлено: {}", m.getId(), e.getMessage());
        } catch (RuntimeException e) {
            m.retryLater(e.toString(), now, props.outbound().maxAttempts());
            metrics.counter("chat.outbound.retries").increment();
            log.warn("Сообщение #{}: временная ошибка, попытка {}: {}", m.getId(), m.getAttempts(), e.toString());
        }
    }

    @Configuration
    static class SenderConfig {

        @Bean
        MessageSender messageSender(ChatProperties props, TokenStore store, Clock clock) {
            return props.chatapp().sendingEnabled() ? new ChatAppClient(props.chatapp(), store, clock) : new LogSender();
        }
    }
}
