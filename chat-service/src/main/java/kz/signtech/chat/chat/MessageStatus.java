package kz.signtech.chat.chat;

import java.util.Locale;

/**
 * Статус исходящего. Идёт только вперёд: PENDING → SENT → DELIVERED → READ.
 * ChatApp не гарантирует порядок событий: «прочитано» может прийти раньше «доставлено».
 */
public enum MessageStatus {
    PENDING,
    SENT,
    DELIVERED,
    READ,
    FAILED;

    public boolean canMoveTo(MessageStatus next) {
        if (next == null || next == PENDING || this == FAILED) {
            return false;
        }
        if (next == FAILED) {
            return this == PENDING || this == SENT;
        }
        return next.ordinal() > ordinal();
    }

    /** Названия статусов ChatApp: viewed = прочитано, error = не доставлено. */
    public static MessageStatus fromChatApp(String s) {
        if (s == null) {
            return null;
        }
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "viewed", "read" -> READ;
            case "delivered" -> DELIVERED;
            case "sent" -> SENT;
            case "error", "failed" -> FAILED;
            default -> null;
        };
    }
}
