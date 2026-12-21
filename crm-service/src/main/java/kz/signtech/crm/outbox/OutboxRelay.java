package kz.signtech.crm.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.TimeUnit;
import kz.signtech.crm.events.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Доставляет события из outbox в Kafka. Гарантия — «хотя бы один раз»: если приложение упадёт
 * после отправки, но до отметки published_at, событие уйдёт повторно. Поэтому потребители идемпотентны.
 *
 * <p>Порядок: события отправляются строго по id, и при первой ошибке пачка останавливается —
 * иначе «Заказ выполнен» мог бы обогнать «Заказ создан».
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    static final String HEADER_EVENT_ID = "eventId";
    static final String HEADER_EVENT_TYPE = "eventType";

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties props;
    private final Clock clock;
    private final MeterRegistry metrics;

    OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka, OutboxProperties props, Clock clock,
            MeterRegistry metrics) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.props = props;
        this.clock = clock;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${crm.outbox.poll-interval:1s}")
    @SchedulerLock(name = "outbox-relay", lockAtMostFor = "PT1M")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outbox.lockBatch(props.batchSize());
        for (OutboxEvent e : batch) {
            try {
                var record = new ProducerRecord<>(Topics.forAggregate(e.getAggregateType()),
                        String.valueOf(e.getAggregateId()), e.getPayload());
                record.headers().add(HEADER_EVENT_ID, e.getEventId().toString().getBytes());
                record.headers().add(HEADER_EVENT_TYPE, e.getEventType().getBytes());
                // Ждём подтверждения брокера (acks=all): отметку ставим только за то, что Kafka точно приняла
                kafka.send(record).get(props.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
                e.markPublished(now());
                metrics.counter("crm.outbox.published", "type", e.getEventType()).increment();
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                e.markFailed(ex.toString());
                metrics.counter("crm.outbox.failures").increment();
                log.warn("Не удалось отправить событие {} в Kafka, повторим позже: {}", e.getEventId(), ex.toString());
                break;
            }
        }
    }

    /** Отправленные события храним неделю — для разбора инцидентов, потом чистим. */
    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Almaty")
    @SchedulerLock(name = "outbox-cleanup", lockAtMostFor = "PT10M")
    @Transactional
    public void cleanup() {
        int deleted = outbox.deletePublishedBefore(now().minus(Duration.ofDays(7)));
        if (deleted > 0) {
            log.info("Удалено отправленных событий outbox: {}", deleted);
        }
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
