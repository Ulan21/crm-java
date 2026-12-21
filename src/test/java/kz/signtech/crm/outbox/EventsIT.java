package kz.signtech.crm.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kz.signtech.crm.support.IntegrationTest;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

/** Путь события целиком: транзакция → outbox → Kafka → потребитель → уведомление. */
class EventsIT extends IntegrationTest {

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Test
    void orderEventTravelsThroughOutboxToKafkaAndNotification() throws Exception {
        long orderId = createOrder();

        // 1. Событие записано в outbox той же транзакцией
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'OrderCreated'",
                Long.class, orderId)).isEqualTo(1);

        // 2. Relay отправил его в Kafka и отметил
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(
                jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Long.class))
                .isZero());

        // 3. Сообщение в топике: ключ = id заказа (порядок в партиции), заголовок eventId — как в outbox
        String eventId = jdbc.queryForObject(
                "SELECT event_id::text FROM outbox_events WHERE aggregate_id = ? AND event_type = 'OrderCreated'",
                String.class, orderId);
        List<ConsumerRecord<String, String>> records = readAll(Topics.ORDERS, r -> r.value().contains(eventId));
        assertThat(records).hasSize(1);
        assertThat(records.getFirst().key()).isEqualTo(String.valueOf(orderId));
        assertThat(new String(records.getFirst().headers().lastHeader("eventId").value())).isEqualTo(eventId);
        String body = records.getFirst().value();
        assertThat(JsonPath.<String>read(body, "$.type")).isEqualTo("OrderCreated");
        assertThat(JsonPath.<String>read(body, "$.data.number")).isEqualTo("ST-1000");

        // 4. Потребитель сформировал уведомление
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(notifier.sent())
                .contains("Новый заказ ST-1000 на 52 000 ₸ — Алматы"));
    }

    @Test
    void rolledBackTransactionLeavesNoEvent() throws Exception {
        // Неверный телефон — заказ не создаётся, значит и события быть не должно
        call(post("/api/orders"), adminToken(), """
                {"client":{"phone":"123"},"items":[{"name":"X","price":1,"quantity":1}]}
                """).andExpect(status().isUnprocessableContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Long.class)).isZero();
    }

    /** Kafka доставляет «хотя бы один раз». Дубль того же eventId не должен дать второе уведомление. */
    @Test
    void duplicateEventIsProcessedOnce() throws Exception {
        String eventId = UUID.randomUUID().toString();
        String message = envelope(eventId, "LeadCreated", """
                {"leadId":77,"name":"Дубль","phone":"77010000000","productName":"LED","branchId":null,"source":"SITE"}
                """);

        kafka.send(Topics.LEADS, "77", message).get();
        kafka.send(Topics.LEADS, "77", message).get();
        kafka.send(Topics.LEADS, "77", envelope(UUID.randomUUID().toString(), "LeadCreated", """
                {"leadId":78,"name":"Маркер","phone":"77010000001","productName":null,"branchId":null,"source":"SITE"}
                """)).get();

        // «Маркер» отправлен последним в ту же партицию: когда он пришёл, оба дубля уже прочитаны
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(notifier.sent())
                .anyMatch(t -> t.contains("Маркер")));
        assertThat(notifier.sent()).filteredOn(t -> t.contains("Дубль")).hasSize(1);
    }

    /** Сообщение, которое не удаётся обработать, после повторов уходит в DLT и не блокирует остальные. */
    @Test
    void poisonMessageGoesToDeadLetterTopic() throws Exception {
        String poisonId = UUID.randomUUID().toString();
        kafka.send(Topics.LEADS, "90", envelope(poisonId, "LeadCreated", """
                {"leadId":90,"name":"POISON","phone":"77010000000","productName":null,"branchId":null,"source":"SITE"}
                """)).get();
        kafka.send(Topics.LEADS, "90", envelope(UUID.randomUUID().toString(), "LeadCreated", """
                {"leadId":91,"name":"После яда","phone":"77010000001","productName":null,"branchId":null,"source":"SITE"}
                """)).get();

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(notifier.sent())
                .anyMatch(t -> t.contains("После яда")));
        List<ConsumerRecord<String, String>> dead = readAll(Topics.LEADS + "-dlt", r -> r.value().contains(poisonId));
        assertThat(dead).hasSize(1);
        assertThat(dead.getFirst().headers().lastHeader("kafka_dlt-exception-message")).isNotNull();
        // отметка «обработано» откатилась вместе с ошибкой
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?::uuid",
                Long.class, poisonId)).isZero();
    }

    @Test
    void brokenJsonGoesStraightToDlt() throws Exception {
        String marker = "broken-" + UUID.randomUUID();
        kafka.send(Topics.LEADS, "1", "{not json " + marker).get();

        List<ConsumerRecord<String, String>> dead = readAll(Topics.LEADS + "-dlt", r -> r.value().contains(marker));
        assertThat(dead).hasSize(1);
    }

    private List<ConsumerRecord<String, String>> readAll(String topic,
            java.util.function.Predicate<ConsumerRecord<String, String>> filter) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (var consumer = consumer(topic)) {
            await().atMost(Duration.ofSeconds(20)).until(() -> {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    if (filter.test(r)) {
                        found.add(r);
                    }
                });
                return !found.isEmpty();
            });
            // дочитываем хвост, чтобы поймать возможные дубли
            consumer.poll(Duration.ofSeconds(1)).forEach(r -> {
                if (filter.test(r)) {
                    found.add(r);
                }
            });
        }
        return found;
    }

    private long createOrder() throws Exception {
        String admin = adminToken();
        long productId = ((Number) read(call(post("/api/products"), admin, """
                {"sku":"LED-P10","name":"LED-модуль P10","price":12500}
                """), "$.id")).longValue();
        return ((Number) read(call(post("/api/orders"), admin, """
                {"client":{"name":"Ерлан","phone":"87771234567"},"branchId":%d,
                 "items":[{"productId":%d,"quantity":4},{"name":"Доставка","price":2000,"quantity":1}]}
                """.formatted(branchId("ALA"), productId)).andExpect(status().isCreated()), "$.id")).longValue();
    }

    private static String envelope(String eventId, String type, String data) {
        return """
                {"eventId":"%s","type":"%s","aggregateType":"LEAD","aggregateId":1,
                 "occurredAt":"2026-12-21T07:00:00Z","data":%s}
                """.formatted(eventId, type, data.strip());
    }
}
