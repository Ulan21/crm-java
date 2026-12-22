package kz.signtech.chat;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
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
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

/**
 * Чат-сервис целиком: настоящие PostgreSQL и Kafka, ChatApp — поддельный HTTP-сервер (WireMock).
 * Вебхуки — в формате боевых вебхуков ChatApp.
 */
@SpringBootTest(properties = {
    "chat.chatapp.email=bot@signtech.kz",
    "chat.chatapp.password=secret",
    "chat.chatapp.app-id=app-1",
    "chat.chatapp.license-id=" + ChatIT.LICENSE,
    "chat.chatapp.webhook-secret=" + ChatIT.SECRET,
    "chat.outbound.poll-interval=200ms",
    "chat.alerts.poll-interval=300ms",
    "chat.outbox.poll-interval=200ms"
})
@AutoConfigureMockMvc
@EnableWireMock(@ConfigureWireMock(name = "chatapp", baseUrlProperties = "chat.chatapp.base-url"))
class ChatIT {

    static final String LICENSE = "100500";
    static final String SECRET = "hook-secret";
    static final String JWT_SECRET = "dev-only-secret-change-me-0123456789abcdef";
    static final long CHANNEL = 1307;
    static final String SEND_PATH = "/licenses/" + LICENSE + "/messengers/grWhatsApp/chats/%s/messages/text";

    private static PostgreSQLContainer postgres;
    private static KafkaContainer kafka;

    @InjectWireMock("chatapp")
    WireMockServer chatapp;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    KafkaProperties kafkaProperties;

    @DynamicPropertySource
    static synchronized void infrastructure(DynamicPropertyRegistry registry) {
        var env = System.getenv();
        if (env.containsKey("TEST_CHATS_DB_URL")) {
            registry.add("spring.datasource.url", () -> env.get("TEST_CHATS_DB_URL"));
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
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE messages, chats, channel_managers, outbox_events, provider_tokens RESTART IDENTITY CASCADE");
        jdbc.update("UPDATE channels SET queue_ptr = NULL, auto_assign = TRUE");
        chatapp.resetAll();
        chatapp.stubFor(post("/tokens").willReturn(okJson("""
                {"data":{"accessToken":"ACCESS-1","accessTokenEndTime":%d,"refreshToken":"REFRESH-1",
                 "refreshTokenEndTime":%d}}""".formatted(Instant.now().plusSeconds(86400).getEpochSecond(),
                Instant.now().plusSeconds(14 * 86400).getEpochSecond()))));
        // Айдана и Ерлан — в очереди, Болат видит канал, но новые чаты не получает
        call(put("/api/chats/channels/" + CHANNEL + "/managers"), head(), """
                {"autoAssign":true,"managers":[
                  {"managerId":11,"managerName":"Айдана","inQueue":true},
                  {"managerId":12,"managerName":"Ерлан","inQueue":true},
                  {"managerId":13,"managerName":"Болат","inQueue":false}]}""").andExpect(status().isOk());
    }

    @Test
    void webhookNeedsSecretAndToleratesEmptyBody() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/chats/webhook/chatapp/wrong").contentType(MediaType.APPLICATION_JSON)
                .content(inbound("77011234567", "1", "Привет"))).andExpect(status().isForbidden());
        // пустой POST — так ChatApp проверяет адрес при регистрации
        mvc.perform(MockMvcRequestBuilders.post("/api/chats/webhook/chatapp/" + SECRET)).andExpect(status().isOk());
        assertThat(count("chats")).isZero();
    }

    @Test
    void otherLicenseIsIgnored() throws Exception {
        webhook(inbound("77011234567", "1", "Привет").replace(LICENSE, "99999"));
        assertThat(count("chats")).isZero();
    }

    @Test
    void newClientsAreDistributedRoundRobin() throws Exception {
        webhook(inbound("77011110001", "A1", "Здравствуйте"));
        webhook(inbound("77011110002", "A2", "Добрый день"));
        webhook(inbound("77011110003", "A3", "Есть в наличии?"));

        // по кругу среди тех, кто в очереди (Болат не в очереди): Айдана, Ерлан, снова Айдана
        assertThat(jdbc.queryForList("SELECT manager_name FROM chats ORDER BY id", String.class))
                .containsExactly("Айдана", "Ерлан", "Айдана");
    }

    @Test
    void duplicateWebhookIsStoredOnce() throws Exception {
        String body = inbound("77011234567", "true_77011234567@c.us_3EB0DUP", "Сколько стоит?");
        webhook(body);
        webhook(body);
        // тот же id в коротком виде — это то же сообщение
        webhook(inbound("77011234567", "3EB0DUP", "Сколько стоит?"));

        assertThat(count("messages")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT unread FROM chats", Integer.class)).isEqualTo(1);
    }

    @Test
    void closedChatStaysWithManagerWithinSixHours() throws Exception {
        long chat = chatOf("77012220001", "B1");
        String owner = managerOf(chat);
        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/close"), manager(managerIdOf(chat)), "{\"silent\":true}")
                .andExpect(status().isOk());
        assertThat(listedIds(head())).doesNotContain(chat);   // закрытый пропадает из списка

        webhook(inbound("77012220001", "B2", "Ещё вопрос"));

        assertThat(managerOf(chat)).isEqualTo(owner);
        assertThat(listedIds(head())).contains(chat);
    }

    @Test
    void chatClosedLongAgoGoesToQueueAgain() throws Exception {
        long chat = chatOf("77012220002", "C1");   // Айдана
        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/close"), manager(11), "{\"silent\":true}");
        jdbc.update("UPDATE chats SET closed_at = now() - interval '7 hours' WHERE id = ?", chat);

        webhook(inbound("77012220002", "C2", "Здравствуйте, это снова я"));

        assertThat(managerOf(chat)).isEqualTo("Ерлан");   // следующий по кругу
    }

    @Test
    void silenceForADayIsNewSession() throws Exception {
        long chat = chatOf("77012220003", "D1");   // Айдана
        jdbc.update("UPDATE chats SET last_inbound_at = now() - interval '10 days' WHERE id = ?", chat);

        webhook(inbound("77012220003", "D2", "Добрый день"));

        assertThat(managerOf(chat)).isEqualTo("Ерлан");
    }

    @Test
    void managerReplyGoesToChatAppAndStatusComesBack() throws Exception {
        chatapp.stubFor(post(urlEqualTo(SEND_PATH.formatted("77013330001@c.us")))
                .willReturn(okJson("{\"data\":{\"id\":\"true_77013330001@c.us_3EB0REPLY\"}}")));
        long chat = chatOf("77013330001", "E1");

        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/messages"), manager(managerIdOf(chat)),
                "{\"text\":\"Добрый день! Да, в наличии\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));

        await().atMost(Duration.ofSeconds(10)).until(() -> "SENT".equals(statusOf("3EB0REPLY")));
        chatapp.verify(postRequestedFor(urlEqualTo(SEND_PATH.formatted("77013330001@c.us")))
                .withHeader("Authorization", equalTo("ACCESS-1"))
                .withRequestBody(matchingJsonPath("$.text", equalTo("Добрый день! Да, в наличии"))));

        // эхо нашего же сообщения вебхуком не создаёт дубль, а статусы идут только вперёд
        webhook(outboundEcho("77013330001", "true_77013330001@c.us_3EB0REPLY", "Добрый день! Да, в наличии"));
        webhook(statusEvent("3EB0REPLY", "viewed"));
        webhook(statusEvent("3EB0REPLY", "delivered"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE direction = 'OUT'", Long.class)).isEqualTo(1);
        assertThat(statusOf("3EB0REPLY")).isEqualTo("READ");
        assertThat(jdbc.queryForObject("SELECT unread FROM chats WHERE id = ?", Integer.class, chat)).isZero();
    }

    @Test
    void expiredTokenIsRenewedOnce() throws Exception {
        jdbc.update("""
                INSERT INTO provider_tokens (provider, access_token, access_until, refresh_token, refresh_until)
                VALUES ('chatapp', 'STALE', now() + interval '1 day', 'REFRESH-0', now() + interval '10 days')""");
        String path = SEND_PATH.formatted("77013330002@c.us");
        chatapp.stubFor(post(urlEqualTo(path)).withHeader("Authorization", equalTo("STALE"))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.unauthorized()));
        chatapp.stubFor(post(urlEqualTo(path)).withHeader("Authorization", equalTo("ACCESS-2"))
                .willReturn(okJson("{\"data\":{\"id\":\"3EB0T2\"}}")));
        chatapp.stubFor(post("/tokens/refresh").withHeader("Refresh", equalTo("REFRESH-0")).willReturn(okJson("""
                {"data":{"accessToken":"ACCESS-2","accessTokenEndTime":%d}}"""
                .formatted(Instant.now().plusSeconds(86400).getEpochSecond()))));
        long chat = chatOf("77013330002", "F1");

        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/messages"), manager(managerIdOf(chat)),
                "{\"text\":\"Счёт отправили\"}").andExpect(status().isAccepted());

        await().atMost(Duration.ofSeconds(10)).until(() -> "SENT".equals(statusOf("3EB0T2")));
        // refresh, а не новый токен: новых ChatApp выдаёт не больше 100 в сутки
        chatapp.verify(0, postRequestedFor(urlEqualTo("/tokens")));
    }

    @Test
    void closingSendsCloseMessageUnlessSilent() throws Exception {
        chatapp.stubFor(post(urlPathEqualTo(SEND_PATH.formatted("77014440001@c.us")))
                .willReturn(okJson("{\"data\":{\"id\":\"3EB0CLOSE\"}}")));
        long chat = chatOf("77014440001", "G1");

        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/close"), manager(managerIdOf(chat)), "{}")
                .andExpect(jsonPath("$.closed").value(true));

        await().atMost(Duration.ofSeconds(10)).until(() -> "SENT".equals(statusOf("3EB0CLOSE")));
        assertThat(jdbc.queryForObject("SELECT author_name FROM messages WHERE external_id = '3EB0CLOSE'", String.class))
                .isEqualTo("[Завершение]");
        assertThat(jdbc.queryForObject("SELECT text FROM messages WHERE external_id = '3EB0CLOSE'", String.class))
                .contains("https://whatsapp.com/channel/0029Vb8UJ687tkj4Aeuik83R");
    }

    @Test
    void foreignChatIsReadOnlyAndHiddenOutsideChannel() throws Exception {
        long chat = chatOf("77015550001", "H1");   // Айдана
        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/messages"), manager(12), "{\"text\":\"Я отвечу\"}")
                .andExpect(status().isForbidden());
        // не подключён к каналу — чата для него нет
        call(get("/api/chats/" + chat), manager(99), null).andExpect(status().isNotFound());
        // руководитель может передать чужой чат
        call(MockMvcRequestBuilders.post("/api/chats/" + chat + "/assign"), head(), "{\"managerId\":12}")
                .andExpect(jsonPath("$.managerName").value("Ерлан"));
    }

    @Test
    void unansweredChatProducesOneEvent() throws Exception {
        long chat = chatOf("77016660001", "K1");
        jdbc.update("UPDATE chats SET last_message_at = now() - interval '15 minutes' WHERE id = ?", chat);

        List<String> events = readEvents(chat, 1);

        String event = events.getFirst();
        assertThat((String) JsonPath.read(event, "$.type")).isEqualTo("ChatUnanswered");
        assertThat((String) JsonPath.read(event, "$.data.managerName")).isEqualTo("Айдана");
        assertThat((String) JsonPath.read(event, "$.data.channelName")).isEqualTo("SignTech основной (ИИ)");
        Thread.sleep(1000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Long.class, chat))
                .isEqualTo(1);
    }

    @Test
    void apiNeedsChatsSection() throws Exception {
        mvc.perform(get("/api/chats")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/chats").header("Authorization", "Bearer " + jwt(11, "Айдана", false, "SECTION_ORDERS")))
                .andExpect(status().isForbidden());
    }

    // ---------- helpers ----------

    private long chatOf(String phone, String messageId) throws Exception {
        webhook(inbound(phone, messageId, "Здравствуйте"));
        return jdbc.queryForObject("SELECT id FROM chats WHERE ext_chat_id = ?", Long.class, phone + "@c.us");
    }

    private String managerOf(long chat) {
        return jdbc.queryForObject("SELECT manager_name FROM chats WHERE id = ?", String.class, chat);
    }

    private long managerIdOf(long chat) {
        return jdbc.queryForObject("SELECT manager_id FROM chats WHERE id = ?", Long.class, chat);
    }

    private String statusOf(String externalId) {
        return jdbc.queryForList("SELECT status FROM messages WHERE external_id = ?", String.class, externalId)
                .stream().findFirst().orElse(null);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private List<Long> listedIds(String token) throws Exception {
        String body = call(get("/api/chats"), token, null).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        List<Number> ids = JsonPath.read(body, "$.items[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private void webhook(String body) throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/chats/webhook/chatapp/" + SECRET)
                .contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk());
    }

    private static String inbound(String phone, String id, String text) {
        return """
                {"meta":{"type":"message","licenseId":"%s","messengerType":"grWhatsApp"},
                 "data":[{"id":"%s","type":"text","time":%d,"fromMe":false,
                   "fromUser":{"id":"%s@c.us","name":"Клиент %s","phone":"%s"},
                   "chat":{"id":"%s@c.us","phone":"%s"},"message":{"text":"%s"}}]}"""
                .formatted(LICENSE, id, Instant.now().getEpochSecond(), phone, phone.substring(7), phone, phone, phone,
                        text);
    }

    private static String outboundEcho(String phone, String id, String text) {
        return """
                {"meta":{"type":"message","licenseId":"%s"},
                 "data":[{"id":"%s","type":"text","time":%d,"fromMe":true,"fromApi":true,"status":"sent",
                   "chat":{"id":"%s@c.us","phone":"%s"},"message":{"text":"%s"}}]}"""
                .formatted(LICENSE, id, Instant.now().getEpochSecond(), phone, phone, text);
    }

    private static String statusEvent(String id, String value) {
        return """
                {"meta":{"type":"messageStatus","licenseId":"%s"},"data":[{"id":"%s","type":"%s"}]}"""
                .formatted(LICENSE, id, value);
    }

    private List<String> readEvents(long chat, int expected) {
        Map<String, Object> config = new HashMap<>(kafkaProperties.buildConsumerProperties());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<String> found = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(Topics.CHATS));
            await().atMost(Duration.ofSeconds(20)).until(() -> {
                consumer.poll(Duration.ofMillis(300)).forEach(r -> {
                    // payload хранится в jsonb, поэтому сравниваем поля, а не строку
                    if (String.valueOf(chat).equals(r.key()) && r.value().contains("77016660001")) {
                        found.add(r.value());
                    }
                });
                return found.size() >= expected;
            });
        }
        return found;
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String json) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8));
        }
        return mvc.perform(request);
    }

    private static String head() {
        return jwt(1, "Руководитель", true, "SECTION_CHATS");
    }

    private static String manager(long id) {
        String name = switch ((int) id) {
            case 11 -> "Айдана";
            case 12 -> "Ерлан";
            default -> "Сотрудник " + id;
        };
        return jwt(id, name, false, "SECTION_CHATS");
    }

    private static String jwt(long id, String name, boolean allBranches, String authority) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(JWT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        var claims = JwtClaimsSet.builder().issuer("crm").subject(String.valueOf(id)).issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300)).claim("name", name).claim("branch", 1)
                .claim("all_branches", allBranches).claim("authorities", List.of(authority)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
