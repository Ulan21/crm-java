package kz.signtech.chat.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class ChatDtos {

    private ChatDtos() {
    }

    public record ChatDto(Long id, Long channelId, String channelName, String extChatId, boolean group,
            String phone, String contactName, Long managerId, String managerName, int unread, String lastMessage,
            MessageDirection lastDirection, Instant lastMessageAt, Instant lastInboundAt, boolean closed,
            boolean waiting) {
    }

    public record MessageDto(Long id, MessageDirection direction, String kind, String text, String mediaUrl,
            String fileName, MessageStatus status, String authorName, String error, Instant createdAt) {
    }

    public record SendRequest(@NotBlank @Size(max = 4096) String text) {
    }

    /** managerId = null — снять ответственного. */
    public record AssignRequest(Long managerId) {
    }

    /** silent — закрыть без сообщения клиенту. */
    public record CloseRequest(Boolean silent) {
    }

    public record CloseMessageSettings(boolean enabled, @Size(max = 4000) String text) {
    }

    public record UnreadTotal(long unread) {
    }

    public record PageDto<T>(List<T> items, int page, int size, long total) {
    }
}
