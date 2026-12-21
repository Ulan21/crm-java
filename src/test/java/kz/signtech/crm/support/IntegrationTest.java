package kz.signtech.crm.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * База для интеграционных тестов: настоящее приложение + настоящий PostgreSQL.
 * Контейнер один на все тестовые классы (singleton) — поднимается один раз за прогон.
 * Локально без Docker можно указать готовую базу: TEST_DB_URL=jdbc:postgresql://localhost:5433/crm_test
 */
@SpringBootTest(properties = "crm.bootstrap.admin-password=" + IntegrationTest.ADMIN_PASSWORD)
@AutoConfigureMockMvc
public abstract class IntegrationTest {

    public static final String ADMIN_PASSWORD = "admin-password";
    public static final String WEBHOOK_SECRET = "dev-webhook-secret";

    private static PostgreSQLContainer postgres;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        String external = System.getenv("TEST_DB_URL");
        if (external != null) {
            registry.add("spring.datasource.url", () -> external);
            registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USER", "crm"));
            registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", "crm"));
            return;
        }
        synchronized (IntegrationTest.class) {
            if (postgres == null) {
                postgres = new PostgreSQLContainer("postgres:18-alpine");
                postgres.start();
            }
        }
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    /** Каждый тест начинает с чистых данных; справочники и администратор остаются. */
    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE refresh_tokens, comments, history, order_items, leads, orders, clients, products RESTART IDENTITY CASCADE");
        jdbc.execute("DELETE FROM managers WHERE login <> 'admin'");
        jdbc.execute("UPDATE managers SET active = TRUE");
        jdbc.execute("ALTER SEQUENCE order_number_seq RESTART WITH 1000");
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
