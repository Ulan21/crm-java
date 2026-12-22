package kz.signtech.chat.chatapp;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import kz.signtech.chat.ChatProperties;
import kz.signtech.chat.chatapp.TokenStore.Tokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * API ChatApp (api.chatapp.online/v1). Авторизация: POST /tokens по email/паролю/appId,
 * продление — POST /tokens/refresh с заголовком Refresh. На 401 один раз берём свежий токен.
 */
class ChatAppClient implements MessageSender {

    private static final Logger log = LoggerFactory.getLogger(ChatAppClient.class);
    private static final Duration MARGIN = Duration.ofMinutes(5);

    private final RestClient http;
    private final ChatProperties.ChatApp config;
    private final TokenStore store;
    private final Clock clock;
    private final ReentrantLock tokenLock = new ReentrantLock();

    ChatAppClient(ChatProperties.ChatApp config, TokenStore store, Clock clock) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(20));
        this.http = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(timeouts)
                .defaultHeader("Lang", "ru").build();
        this.config = config;
        this.store = store;
        this.clock = clock;
    }

    @Override
    public String sendText(String extChatId, String text) {
        // id чата содержит «@» — его ChatApp ждёт в пути как есть
        String path = "/licenses/%s/messengers/%s/chats/%s/messages/text".formatted(config.licenseId(),
                config.messenger(), URLEncoder.encode(extChatId, StandardCharsets.UTF_8).replace("%40", "@"));
        for (int attempt = 0; ; attempt++) {
            try {
                JsonNode res = http.post().uri(path).header("Authorization", token(attempt > 0))
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("text", text))
                        .retrieve().body(JsonNode.class);
                String id = ChatAppParser.normalizeId(res == null ? null : res.path("data").path("id").asString(null));
                if (id == null) {
                    throw new IllegalStateException("ChatApp не вернул id сообщения");
                }
                return id;
            } catch (HttpClientErrorException e) {
                if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && attempt == 0) {
                    continue;
                }
                if (e.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS || e.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                    throw e;   // временно: повторим позже
                }
                String body = e.getResponseBodyAsString();
                throw new PermanentFailure("HTTP " + e.getStatusCode().value() + " "
                        + body.substring(0, Math.min(body.length(), 300)));
            }
        }
    }

    private String token(boolean force) {
        tokenLock.lock();
        try {
            Instant now = Instant.now(clock);
            Tokens t = store.load().orElse(null);
            if (!force && t != null && t.accessUntil().minus(MARGIN).isAfter(now)) {
                return t.access();
            }
            if (t != null && t.refresh() != null && t.refreshUntil() != null && t.refreshUntil().minus(MARGIN).isAfter(now)) {
                try {
                    return save(http.post().uri("/tokens/refresh").header("Refresh", t.refresh())
                            .retrieve().body(JsonNode.class));
                } catch (RuntimeException e) {
                    log.warn("ChatApp: продлить токен не удалось ({}), берём новый", e.toString());
                }
            }
            return save(http.post().uri("/tokens").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("email", config.email(), "password", config.password(), "appId", config.appId()))
                    .retrieve().body(JsonNode.class));
        } finally {
            tokenLock.unlock();
        }
    }

    private String save(JsonNode res) {
        JsonNode d = res.path("data");
        String access = d.path("accessToken").asString(null);
        if (access == null) {
            throw new IllegalStateException("ChatApp не выдал токен");
        }
        long accessEnd = d.path("accessTokenEndTime").asLong(0);
        long refreshEnd = d.path("refreshTokenEndTime").asLong(0);
        store.save(new Tokens(access, Instant.ofEpochSecond(accessEnd), d.path("refreshToken").asString(null),
                refreshEnd == 0 ? null : Instant.ofEpochSecond(refreshEnd)));
        return access;
    }
}
