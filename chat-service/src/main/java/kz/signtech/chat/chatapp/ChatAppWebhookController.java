package kz.signtech.chat.chatapp;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import kz.signtech.chat.ChatProperties;
import kz.signtech.chat.chat.ChatService;
import kz.signtech.chat.chat.IncomingMessage;
import kz.signtech.chat.chat.MessageStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Вебхук ChatApp: события message (входящие и исходящие) и messageStatus.
 * ChatApp ждёт ответ не дольше 4 секунд и повторяет событие только один раз — поэтому
 * никаких походов наружу здесь: сохранить и ответить. Каждое сообщение — своя транзакция.
 */
@RestController
@RequestMapping("/api/chats/webhook/chatapp")
public class ChatAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(ChatAppWebhookController.class);
    private static final Map<String, Boolean> OK = Map.of("ok", true);

    private final ChatService chats;
    private final ChatProperties.ChatApp config;
    private final JsonMapper json;
    private final MeterRegistry metrics;

    public ChatAppWebhookController(ChatService chats, ChatProperties props, JsonMapper json, MeterRegistry metrics) {
        this.chats = chats;
        this.config = props.chatapp();
        this.json = json;
        this.metrics = metrics;
    }

    @PostMapping("/{secret}")
    public ResponseEntity<Map<String, Boolean>> receive(@PathVariable String secret,
            @RequestBody(required = false) byte[] body) {
        if (!MessageDigest.isEqual(config.webhookSecret().getBytes(StandardCharsets.UTF_8),
                secret.getBytes(StandardCharsets.UTF_8))) {
            metrics.counter("chat.webhook.rejected").increment();
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        JsonNode root;
        try {
            root = body == null || body.length == 0 ? null : json.readTree(body);
        } catch (JacksonException e) {
            root = null;
        }
        // пустой POST — так ChatApp проверяет адрес при регистрации вебхука
        if (root == null || !root.isObject()) {
            return ResponseEntity.ok(OK);
        }
        JsonNode meta = root.path("meta");
        String license = meta.path("licenseId").asString(config.licenseId());
        if (!config.licenseId().equals(license)) {
            return ResponseEntity.ok(OK);   // чужая линия: на той же учётке ChatApp есть и другие филиалы
        }
        String type = meta.path("type").asString(root.path("type").asString(""));
        JsonNode data = root.path("data");
        Iterable<JsonNode> items = data.isArray() ? data : java.util.List.of(data);
        for (JsonNode item : items) {
            if (!item.isObject()) {
                continue;
            }
            if (type.equals("messageStatus")) {
                // статус ChatApp кладёт то в status, то в type: sent / delivered / viewed / error
                MessageStatus status = MessageStatus.fromChatApp(item.path("status").asString(item.path("type").asString(null)));
                String id = ChatAppParser.normalizeId(item.path("id").asString(item.path("messageId").asString(null)));
                chats.applyStatus(id, status);
                continue;
            }
            if (!type.isEmpty() && !type.equals("message")) {
                continue;
            }
            IncomingMessage m = ChatAppParser.parse(item);
            if (m == null) {
                log.warn("ChatApp: сообщение без id чата");
                continue;
            }
            try {
                receiveWithRetry(m);
            } catch (RuntimeException e) {
                // одно битое сообщение не должно ронять пачку: ChatApp повторит всё только один раз
                log.error("ChatApp: не удалось сохранить сообщение {}", m.externalId(), e);
            }
        }
        return ResponseEntity.ok(OK);
    }

    /**
     * Два первых сообщения нового клиента пришли одновременно: обе транзакции создают чат,
     * вторая упирается в UNIQUE(channel_id, ext_chat_id). Повтор уже найдёт чат первой.
     */
    private void receiveWithRetry(IncomingMessage m) {
        try {
            chats.receive(config.channelId(), m);
        } catch (DataIntegrityViolationException race) {
            chats.receive(config.channelId(), m);
        }
    }
}
