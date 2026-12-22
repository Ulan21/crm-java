package kz.signtech.notification;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import kz.signtech.crm.events.Topics;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Сервис уведомлений целиком: настоящие Kafka и PostgreSQL, а Telegram и CRM — поддельные HTTP-серверы
 * (WireMock). Проверяем ровно то, что сервис отправляет по сети.
 */
@SpringBootTest(properties = {
    "notification.telegram.bot-token=TEST",
    "notification.telegram.chat-id=-100",
    "notification.kafka.retry.initial-interval=100ms",
    "notification.kafka.retry.max-elapsed=500ms",
    "spring.kafka.consumer.group-id=notification-it"
})
@AutoConfigureMockMvc
@EnableWireMock({
    @ConfigureWireMock(name = "telegram", baseUrlProperties = "notification.telegram.base-url"),
    @ConfigureWireMock(name = "crm", baseUrlProperties = "notification.crm.base-url")
})
class NotificationIT {

    static final String SECRET = "dev-only-secret-change-me-0123456789abcdef";

    private static PostgreSQLContainer postgres;
    private static KafkaContainer kafka;

    @InjectWireMock("telegram")
    WireMockServer telegram;

    @InjectWireMock("crm")
    WireMockServer crm;

    @Autowired
    KafkaTemplate<String, String> producer;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

    @Autowired
    KafkaProperties kafkaProperties;

    @Autowired
    MockMvc mvc;

    @DynamicPropertySource
    static synchronized void infrastructure(DynamicPropertyRegistry registry) {
        var env = System.getenv();
        if (env.containsKey("TEST_NOTIFICATIONS_DB_URL")) {
            registry.add("spring.datasource.url", () -> env.get("TEST_NOTIFICATIONS_DB_URL"));
            registry.add("spring.datasource.username", () -> env.getOrDefault("TEST_DB_USER", "crm"));
            registry.add("spring.datasource.password", () -> env.getOrDefault("TEST_DB_PASSWORD", "crm"));
        } else {
            if (postgres == null) {
                postgres = new PostgreSQLContainer("postgres:18-alpine");
                postgres.start();
            }
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
        if (env.containsKey("TEST_KAFKA_BOOTSTRAP")) {
            registry.add("spring.kafka.bootstrap-servers", () -> env.get("TEST_KAFKA_BOOTSTRAP"));
        } else {
            if (kafka == null) {
                kafka = new KafkaContainer("apache/kafka-native:4.4.0");
                kafka.start();
            }
            registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        }
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE notifications, processed_events");
        circuitBreakers.circuitBreaker("crm").reset();
        telegram.stubFor(post(urlPathMatching("/botTEST/sendMessage")).willReturn(okJson("{\"ok\":true}")));
    }

    @Test
    void orderCreatedGoesToTelegram() throws Exception {
        String number = number();
        send(Topics.ORDERS, uuid(), "OrderCreated", """
                {"orderId":1,"number":"%s","branchId":1,"branchName":"Алматы","total":52000.00,
                 "source":"SITE","fromIntegration":true}""".formatted(number));

        String expected = "Новый заказ " + number + " на 52 000 ₸ — Алматы (с сайта)";
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> telegram.verify(
                postRequestedFor(urlEqualTo("/botTEST/sendMessage"))
                        .withRequestBody(matchingJsonPath("$.chat_id", equalTo("-100")))
                        .withRequestBody(matchingJsonPath("$.text", equalTo(expected)))));
        await().untilAsserted(() -> assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE text = ? AND channel = 'TELEGRAM'", Long.class, expected))
                .isEqualTo(1));
    }

    /** Kafka доставляет «хотя бы один раз»: дубль того же eventId не даёт второго сообщения в Telegram. */
    @Test
    void duplicateEventIsSentOnce() throws Exception {
        String eventId = uuid();
        String number = number();
        String body = """
                {"leadId":7,"name":"Дубль %s","phone":"77010000000","branchName":null,"source":"SITE"}"""
                .formatted(number);
        send(Topics.LEADS, eventId, "LeadCreated", body);
        send(Topics.LEADS, eventId, "LeadCreated", body);
        String marker = number();
        send(Topics.LEADS, uuid(), "LeadCreated", """
                {"leadId":7,"name":"Маркер %s","phone":"77010000000","source":"SITE"}""".formatted(marker));

        // маркер отправлен последним в ту же партицию (тот же ключ): когда он дошёл, оба дубля уже прочитаны
        await().atMost(Duration.ofSeconds(20)).until(() -> sentTexts().stream().anyMatch(t -> t.contains(marker)));
        assertThat(sentTexts()).filteredOn(t -> t.contains(number)).hasSize(1);
    }

    @Test
    void telegramGlitchIsRetried() throws Exception {
        telegram.stubFor(post(urlPathMatching("/botTEST/sendMessage")).inScenario("glitch")
                .whenScenarioStateIs(Scenario.STARTED).willReturn(aResponse().withStatus(502))
                .willSetStateTo("recovered"));
        telegram.stubFor(post(urlPathMatching("/botTEST/sendMessage")).inScenario("glitch")
                .whenScenarioStateIs("recovered").willReturn(okJson("{\"ok\":true}")));
        String number = number();

        send(Topics.ORDERS, uuid(), "OrderStatusChanged", """
                {"orderId":1,"number":"%s","from":"NEW","to":"CANCELLED","actorId":1}""".formatted(number));

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE text = ?", Long.class, "Заказ " + number + " отменён") == 1);
        telegram.verify(2, postRequestedFor(urlEqualTo("/botTEST/sendMessage"))
                .withRequestBody(matchingJsonPath("$.text", equalTo("Заказ " + number + " отменён"))));
    }

    /** 4xx от Telegram (бот заблокирован) повторять бессмысленно: сообщение сразу в DLT, отметка откатывается. */
    @Test
    void permanentTelegramErrorGoesToDlt() throws Exception {
        telegram.stubFor(post(urlPathMatching("/botTEST/sendMessage"))
                .withRequestBody(matchingJsonPath("$.text", com.github.tomakehurst.wiremock.client.WireMock
                        .containing("POISON")))
                .willReturn(aResponse().withStatus(403).withBody("{\"ok\":false}")));
        String eventId = uuid();
        send(Topics.LEADS, eventId, "LeadCreated", """
                {"leadId":9,"name":"POISON","phone":"77010000000","source":"SITE"}""");

        assertThat(readDlt(Topics.LEADS, eventId)).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?::uuid",
                Long.class, eventId)).isZero();
    }

    @Test
    void brokenJsonGoesStraightToDlt() throws Exception {
        String marker = "broken-" + uuid();
        producer.send(Topics.LEADS, "1", "{not json " + marker).get();

        assertThat(readDlt(Topics.LEADS, marker)).hasSize(1);
    }

    @Test
    void assignmentAsksCrmForManagerName() throws Exception {
        crm.stubFor(get("/internal/managers/5").withHeader("X-Internal-Token", equalTo("dev-internal-token"))
                .willReturn(okJson("{\"id\":5,\"fullName\":\"Айдана\",\"phone\":\"77011112233\",\"active\":true}")));
        String number = number();

        send(Topics.ORDERS, uuid(), "OrderAssigned", """
                {"orderId":1,"number":"%s","managerId":5,"actorId":1}""".formatted(number));

        await().atMost(Duration.ofSeconds(20)).until(() ->
                sentTexts().contains("Заказ " + number + " назначен: Айдана"));
    }

    /**
     * CRM лежит: уведомления всё равно уходят (без имени), а после серии ошибок circuit breaker размыкается,
     * и сервис перестаёт ходить в CRM — не тратит время на таймауты и не добивает упавший сервис.
     */
    @Test
    void crmOutageOpensCircuitBreaker() throws Exception {
        crm.stubFor(get(urlPathMatching("/internal/managers/.*")).willReturn(aResponse().withStatus(503)));
        List<String> numbers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String number = number();
            numbers.add(number);
            send(Topics.ORDERS, uuid(), "OrderAssigned", """
                    {"orderId":%d,"number":"%s","managerId":5,"actorId":1}""".formatted(i, number));
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> numbers.stream()
                .allMatch(n -> sentTexts().contains("Заказ " + n + " назначен: менеджер #5")));
        assertThat(circuitBreakers.circuitBreaker("crm").getState()).isEqualTo(CircuitBreaker.State.OPEN);
        // 8 событий × 2 попытки = 16 вызовов без размыкания; с ним — заметно меньше
        assertThat(crm.findAll(getRequestedFor(urlPathMatching("/internal/managers/.*")))).hasSizeLessThan(16);
    }

    @Test
    void unansweredChatGoesToTelegram() throws Exception {
        String name = "Асель " + number();
        send(Topics.CHATS, uuid(), "ChatUnanswered", """
                {"chatId":3,"channelId":1307,"channelName":"SignTech основной (ИИ)","contactName":"%s",
                 "phone":"77011234567","managerId":11,"managerName":"Айдана","waitingSince":"2026-12-22T05:00:00Z"}"""
                .formatted(name));

        await().atMost(Duration.ofSeconds(20)).until(() -> sentTexts().contains(
                "Клиенту не ответили 10 минут: " + name + " (+7 701 123-45-67) — Айдана, канал «SignTech основной (ИИ)»"));
    }

    @Test
    void historyApiNeedsAdminToken() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(MockMvcRequestBuilders.get("/api/notifications").header("Authorization", "Bearer " + jwt("SECTION_ORDERS")))
                .andExpect(status().isForbidden());

        String number = number();
        send(Topics.ORDERS, uuid(), "OrderStatusChanged", """
                {"orderId":1,"number":"%s","from":"NEW","to":"CANCELLED","actorId":1}""".formatted(number));
        await().atMost(Duration.ofSeconds(20)).until(() -> sentTexts().contains("Заказ " + number + " отменён"));

        mvc.perform(MockMvcRequestBuilders.get("/api/notifications").header("Authorization", "Bearer " + jwt("SECTION_MANAGERS")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.text == 'Заказ " + number + " отменён')].eventType")
                        .value(org.hamcrest.Matchers.contains("OrderStatusChanged")));
    }

    // ---------- helpers ----------

    private void send(String topic, String eventId, String type, String data) throws Exception {
        String envelope = """
                {"eventId":"%s","type":"%s","aggregateType":"ORDER","aggregateId":1,
                 "occurredAt":"2026-12-21T07:00:00Z","data":%s}""".formatted(eventId, type, data);
        producer.send(topic, "1", envelope).get();
    }

    private List<String> sentTexts() {
        return jdbc.queryForList("SELECT text FROM notifications", String.class);
    }

    private List<ConsumerRecord<String, String>> readDlt(String topic, String marker) {
        Map<String, Object> config = new HashMap<>(kafkaProperties.buildConsumerProperties());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic + Topics.DLT_SUFFIX));
            await().atMost(Duration.ofSeconds(20)).until(() -> {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    // в DLT могут писать и другие экземпляры сервиса (другие группы) — считаем только свои
                    var group = r.headers().lastHeader("kafka_dlt-original-consumer-group");
                    if (r.value().contains(marker) && group != null
                            && "notification-it".equals(new String(group.value(), StandardCharsets.UTF_8))) {
                        found.add(r);
                    }
                });
                return !found.isEmpty();
            });
        }
        return found;
    }

    private static String jwt(String authority) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        var claims = JwtClaimsSet.builder().issuer("crm").subject("1").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300)).claim("authorities", List.of(authority)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }

    private static String number() {
        return "T-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
