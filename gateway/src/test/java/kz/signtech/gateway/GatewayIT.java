package kz.signtech.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

/** Gateway с поддельными CRM и сервисом уведомлений (WireMock) и настоящим Redis для лимитов. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnableWireMock({
    @ConfigureWireMock(name = "crm", baseUrlProperties = "CRM_URL"),
    @ConfigureWireMock(name = "notifications", baseUrlProperties = "NOTIFICATION_URL"),
    @ConfigureWireMock(name = "chats", baseUrlProperties = "CHAT_URL")
})
class GatewayIT {

    private static GenericContainer<?> redis;

    @InjectWireMock("crm")
    WireMockServer crm;

    @InjectWireMock("notifications")
    WireMockServer notifications;

    @InjectWireMock("chats")
    WireMockServer chats;

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @DynamicPropertySource
    static synchronized void redis(DynamicPropertyRegistry registry) {
        var env = System.getenv();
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
    }

    @BeforeEach
    void stubs() {
        crm.stubFor(any(anyUrl()).willReturn(okJson("{\"from\":\"crm\"}")));
        notifications.stubFor(any(anyUrl()).willReturn(okJson("{\"from\":\"notifications\"}")));
        chats.stubFor(any(anyUrl()).willReturn(okJson("{\"from\":\"chats\"}")));
    }

    @Test
    void routesByPath() throws Exception {
        assertThat(call("GET", "/api/orders?page=0", ip()).body()).contains("crm");
        assertThat(call("GET", "/api/notifications", ip()).body()).contains("notifications");
        assertThat(call("GET", "/api/chats/channels", ip()).body()).contains("chats");
        crm.verify(getRequestedFor(urlEqualTo("/api/orders?page=0")));
    }

    /**
     * Браузер шлёт Origin даже на запросы к своему же сайту (POST, fetch), а за nginx gateway видит
     * другую схему и порт — и считает запрос кросс-доменным. Адрес фронта обязан быть в CORS_ORIGINS,
     * иначе вход на сайте падает с 403 (так было на демо 22.12.2026).
     */
    @Test
    void corsAllowsOnlyConfiguredOrigin() throws Exception {
        assertThat(post("/api/auth/login", "http://localhost:5173").statusCode()).isEqualTo(200);
        assertThat(post("/api/auth/login", "https://evil.example").statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> post(String path, String origin) throws Exception {
        return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:" + port + path))
                .header("Origin", origin).header("Content-Type", "application/json")
                .header("X-Forwarded-For", ip())
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{}")).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void internalApiIsNotExposed() throws Exception {
        assertThat(call("GET", "/internal/managers/1", ip()).statusCode()).isEqualTo(404);
        crm.verify(0, anyRequestedFor(urlEqualTo("/internal/managers/1")));
    }

    @Test
    void requestIdIsAddedAndForwarded() throws Exception {
        HttpResponse<String> response = call("GET", "/api/orders", ip());
        String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();

        crm.verify(getRequestedFor(urlEqualTo("/api/orders")).withHeader("X-Request-Id", equalTo(requestId)));
        assertThat(requestId).matches("[0-9a-f-]{36}");

        // присланный клиентом id сохраняется — так фронт связывает свой лог с логами сервисов
        var withOwn = HttpRequest.newBuilder(URI.create(url("/api/orders")))
                .header("X-Request-Id", "front-12345678").header("X-Forwarded-For", ip()).build();
        assertThat(http.send(withOwn, HttpResponse.BodyHandlers.ofString()).headers().firstValue("X-Request-Id"))
                .contains("front-12345678");
        crm.verify(getRequestedFor(urlEqualTo("/api/orders")).withHeader("X-Request-Id", matching("front-12345678")));
    }

    /** Вход: 10 запросов «в запас», дальше 1 в секунду. Перебор пароля упирается в 429 ещё до CRM. */
    @Test
    void loginIsRateLimitedPerIp() throws Exception {
        String attacker = ip();
        int passed = 0;
        int tooMany = 0;
        long started = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            int code = call("POST", "/api/auth/login", attacker).statusCode();
            if (code == 429) {
                tooMany++;
            } else {
                passed++;
            }
        }
        // запас 10 + 1 в секунду: сколько прошло, зависит от того, как быстро шли запросы,
        // поэтому считаем от фактического времени, а не жёстким числом (на медленной машине тест «плавал»)
        long seconds = (System.nanoTime() - started) / 1_000_000_000L;
        assertThat(tooMany).isPositive();
        assertThat(passed).isLessThanOrEqualTo(10 + (int) seconds + 1);
        // у другого клиента своя квота
        assertThat(call("POST", "/api/auth/login", ip()).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> call(String method, String path, String clientIp) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url(path)))
                .header("X-Forwarded-For", clientIp)
                .method(method, HttpRequest.BodyPublishers.ofString(method.equals("GET") ? "" : "{}"))
                .header("Content-Type", "application/json")
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    /** Случайный IP — у каждого теста своё «ведро» в Redis. */
    private static String ip() {
        var r = UUID.randomUUID().getMostSignificantBits();
        return "10." + ((r >>> 8) & 0xff) + "." + ((r >>> 16) & 0xff) + "." + ((r >>> 24) & 0xff);
    }
}
