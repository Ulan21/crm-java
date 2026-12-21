package kz.signtech.crm.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * База для интеграционных тестов: настоящее приложение + настоящий PostgreSQL.
 * Контейнер один на все тестовые классы (singleton) — поднимается один раз за прогон.
 * Локально без Docker можно указать готовую базу: TEST_DB_URL=jdbc:postgresql://localhost:5433/crm_test
 */
@SpringBootTest(properties = {
    "crm.bootstrap.admin-password=" + IntegrationTest.ADMIN_PASSWORD,
    "crm.outbox.poll-interval=200ms",
    "crm.kafka.retry.initial-interval=100ms",
    "crm.kafka.retry.max-elapsed=500ms"
})
@AutoConfigureMockMvc
@Import(IntegrationTest.TestBeans.class)
public abstract class IntegrationTest {

    public static final String ADMIN_PASSWORD = "admin-password";
    public static final String WEBHOOK_SECRET = "dev-webhook-secret";

    private static PostgreSQLContainer postgres;
    private static GenericContainer<?> redis;
    private static KafkaContainer kafka;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redisTemplate;

    @Autowired
    protected RecordingNotifier notifier;

    @Autowired
    protected KafkaProperties kafkaProperties;

    @TestConfiguration
    static class TestBeans {

        @Bean
        @Primary
        RecordingNotifier recordingNotifier() {
            return new RecordingNotifier();
        }
    }

    /**
     * PostgreSQL, Redis и Kafka — настоящие. По умолчанию в Testcontainers;
     * без Docker можно указать уже запущенные: TEST_DB_URL, TEST_REDIS_HOST/TEST_REDIS_PORT, TEST_KAFKA_BOOTSTRAP.
     */
    @DynamicPropertySource
    static synchronized void infrastructure(DynamicPropertyRegistry registry) {
        var env = System.getenv();
        if (env.containsKey("TEST_DB_URL")) {
            registry.add("spring.datasource.url", () -> env.get("TEST_DB_URL"));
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

        if (env.containsKey("TEST_REDIS_HOST")) {
            registry.add("spring.data.redis.host", () -> env.get("TEST_REDIS_HOST"));
            registry.add("spring.data.redis.port", () -> env.getOrDefault("TEST_REDIS_PORT", "6379"));
        } else {
            if (redis == null) {
                redis = new GenericContainer<>("redis:8.8-alpine").withExposedPorts(6379);
                redis.start();
            }
            registry.add("spring.data.redis.host", redis::getHost);
            registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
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

    /** Каждый тест начинает с чистых данных; справочники и администратор остаются. */
    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE outbox_events, processed_events, refresh_tokens, comments, history, order_items, leads, orders, clients, products RESTART IDENTITY CASCADE");
        jdbc.execute("DELETE FROM managers WHERE login <> 'admin'");
        jdbc.execute("UPDATE managers SET active = TRUE");
        jdbc.execute("ALTER SEQUENCE order_number_seq RESTART WITH 1000");
        var keys = redisTemplate.keys("crm:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
        notifier.clear();
    }

    /** Простой потребитель Kafka для проверок «что реально ушло в топик». */
    protected KafkaConsumer<String, String> consumer(String topic) {
        Map<String, Object> config = new HashMap<>(kafkaProperties.buildConsumerProperties());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer());
        consumer.subscribe(List.of(topic));
        return consumer;
    }

    // ---------- Хелперы ----------

    protected String login(String login, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"login\":\"%s\",\"password\":\"%s\"}".formatted(login, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, "$.accessToken");
    }

    protected String adminToken() throws Exception {
        return login("admin", ADMIN_PASSWORD);
    }

    /** Создать сотрудника и вернуть его токен. */
    protected String createUser(String login, String role, Long branchId) throws Exception {
        String branch = branchId == null ? "null" : branchId.toString();
        call(post("/api/managers"), adminToken(), """
                {"login":"%s","password":"password1","fullName":"%s","branchId":%s,"roleCode":"%s"}
                """.formatted(login, login, branch, role))
                .andExpect(status().isCreated());
        return login(login, "password1");
    }

    protected long branchId(String code) {
        return jdbc.queryForObject("SELECT id FROM branches WHERE code = ?", Long.class, code);
    }

    protected ResultActions call(MockHttpServletRequestBuilder request, String token, String json) throws Exception {
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8));
        }
        return mvc.perform(request);
    }

    protected ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return call(request, token, null);
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }
}
