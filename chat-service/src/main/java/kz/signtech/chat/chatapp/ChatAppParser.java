package kz.signtech.chat.chatapp;

import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import kz.signtech.chat.chat.IncomingMessage;
import kz.signtech.chat.chat.MessageDirection;
import kz.signtech.chat.chat.MessageStatus;
import tools.jackson.databind.JsonNode;

/**
 * Разбор сообщения ChatApp (событие message). Формат взят из боевых вебхуков линии 8700 484 8888.
 * ChatApp присылает и входящие, и исходящие — в том числе набранные на самом телефоне.
 */
public final class ChatAppParser {

    private ChatAppParser() {
    }

    /** null — сообщение без id чата, сохранять нечего. */
    public static IncomingMessage parse(JsonNode item) {
        boolean out = item.path("fromMe").asBoolean(false) || "out".equals(item.path("side").asString(""));
        JsonNode fromUser = item.path("fromUser");
        JsonNode chat = item.path("chat");
        String extChatId = firstNonBlank(item.path("chatId").asString(null), chat.path("id").asString(null),
                out ? null : fromUser.path("id").asString(null));
        if (extChatId == null) {
            return null;
        }
        boolean group = extChatId.endsWith("@g.us");
        String kind = kind(item);
        JsonNode file = item.path("message").path("file");
        String sender = out || !group ? null : firstNonBlank(fromUser.path("name").asString(null),
                fromUser.path("phone").asString(null));
        String phone = group ? null : digits(firstNonBlank(chat.path("phone").asString(null),
                out ? null : fromUser.path("phone").asString(null), extChatId.split("@")[0]));
        String name = firstNonBlank(chat.path("name").asString(null),
                !out && !group ? fromUser.path("name").asString(null) : null);
        String text = text(item);
        return new IncomingMessage(extChatId, group, out ? MessageDirection.OUT : MessageDirection.IN,
                item.path("fromApi").asBoolean(false),
                normalizeId(firstNonBlank(item.path("id").asString(null), item.path("internalId").asString(null))),
                kind, text.length() > 4000 ? text.substring(0, 4000) : text,
                "text".equals(kind) ? null : file.path("link").asString(null),
                file.path("name").asString(null), time(item), sender, phone, name,
                out ? MessageStatus.fromChatApp(item.path("status").asString(null)) : null);
    }

    /**
     * id сообщения ChatApp бывает полным (true_77011234567@c.us_3EB0…[_участник@c.us]) и коротким (3EB0…).
     * Для дедупликации и статусов храним короткий.
     */
    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return Arrays.stream(raw.split("_"))
                .filter(p -> !p.isEmpty() && !p.contains("@") && !p.equals("true") && !p.equals("false"))
                .findFirst().orElse(raw);
    }

    /** text / image / video / audio / document — как во фронте CRM. */
    static String kind(JsonNode item) {
        String t = item.path("type").asString("text").toLowerCase(Locale.ROOT);
        JsonNode file = item.path("message").path("file");
        String ct = file.path("contentType").asString("").toLowerCase(Locale.ROOT);
        boolean hasFile = file.isObject() && !file.isEmpty();
        if (t.equals("text") && !hasFile) {
            return "text";
        }
        if (t.equals("image") || t.equals("sticker") || ct.startsWith("image/")) {
            return "image";
        }
        if (t.equals("video") || ct.startsWith("video/")) {
            return "video";
        }
        if (t.equals("audio") || t.equals("voice") || t.equals("ptt") || ct.startsWith("audio/")) {
            return "audio";
        }
        return hasFile ? "document" : "text";
    }

    static String text(JsonNode item) {
        JsonNode m = item.path("message");
        String text = firstNonBlank(m.path("text").asString(null), m.path("caption").asString(null));
        if (text != null) {
            return text;
        }
        String t = item.path("type").asString("").toLowerCase(Locale.ROOT);
        if (t.equals("call")) {
            return "📞 Звонок WhatsApp";
        }
        JsonNode loc = m.path("location");
        if (loc.isObject()) {
            return "📍 Геолокация %s,%s".formatted(firstNonBlank(loc.path("lat").asString(null),
                    loc.path("latitude").asString(null), ""), firstNonBlank(loc.path("lng").asString(null),
                    loc.path("longitude").asString(null), ""));
        }
        return switch (t) {
            case "", "text", "file", "image", "video", "audio", "voice", "ptt", "sticker" -> "";
            default -> "[" + t + "]";
        };
    }

    private static Instant time(JsonNode item) {
        JsonNode ts = item.path("time").isMissingNode() || item.path("time").isNull()
                ? item.path("created") : item.path("time");
        try {
            long seconds = ts.isNumber() ? ts.asLong() : Long.parseLong(ts.asString(""));
            return seconds > 0 ? Instant.ofEpochSecond(seconds) : Instant.now();
        } catch (NumberFormatException e) {
            return Instant.now();
        }
    }

    private static String digits(String s) {
        String d = s == null ? "" : s.replaceAll("\\D", "");
        return d.isEmpty() ? null : d;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
