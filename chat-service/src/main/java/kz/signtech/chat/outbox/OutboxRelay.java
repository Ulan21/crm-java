package kz.signtech.chat.outbox;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.TimeUnit;
import kz.signtech.crm.events.Topics;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Доставка событий из outbox в Kafka, как в CRM. ShedLock здесь не нужен: пачку захватывает
 * SELECT … FOR UPDATE SKIP LOCKED, второй экземпляр сервиса возьмёт другие строки.
 * Строгий порядок между экземплярами при этом не гарантирован — для событий «новый диалог» он и не нужен.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 100;

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final MeterRegistry metrics;

    OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka, Clock clock, MeterRegistry metrics) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.clock = clock;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${chat.outbox.poll-interval:1s}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outbox.lockBatch(BATCH);
        for (OutboxEvent e : batch) {
            try {
                var record = new ProducerRecord<>(Topics.forAggregate(e.getAggregateType()),
                        String.valueOf(e.getAggregateId()), e.getPayload());
                record.headers().add("eventId", e.getEventId().toString().getBytes());
                record.headers().add("eventType", e.getEventType().getBytes());
                kafka.send(record).get(10, TimeUnit.SECONDS);
                e.markPublished(now());
                metrics.counter("chat.outbox.published", "type", e.getEventType()).increment();
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                e.markFailed(ex.toString());
                metrics.counter("chat.outbox.failures").increment();
                log.warn("Не удалось отправить событие {} в Kafka, повторим позже: {}", e.getEventId(), ex.toString());
                break;
            }
        }
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Almaty")
    @Transactional
    public void cleanup() {
        outbox.deletePublishedBefore(now().minus(Duration.ofDays(7)));
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
