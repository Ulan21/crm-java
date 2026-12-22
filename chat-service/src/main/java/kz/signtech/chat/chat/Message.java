package kz.signtech.chat.chat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "messages")
public class Message {

    /** Автор автосообщения о закрытии — как в CRM. */
    public static final String CLOSE_MARKER = "[Завершение]";
    /** Автор исходящего, набранного прямо на телефоне. */
    public static final String PHONE = "Телефон";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "chat_id", nullable = false)
    private Long chatId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageDirection direction;

    @Column(name = "external_id")
    private String externalId;

    @Column(nullable = false)
    private String kind;

    @Column(nullable = false)
    private String text;

    @Column(name = "media_url")
    private String mediaUrl;

    @Column(name = "file_name")
    private String fileName;

    @Enumerated(EnumType.STRING)
    private MessageStatus status;

    @Column(name = "author_name")
    private String authorName;

    @Column(name = "author_id")
    private Long authorId;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Message() {
    }

    /** Из вебхука: сообщение клиента или исходящее, которое ChatApp уже отправил сам. */
    public static Message fromWebhook(long chatId, IncomingMessage in) {
        Message m = new Message();
        m.chatId = chatId;
        m.direction = in.direction();
        m.externalId = in.externalId();
        m.kind = in.kind();
        m.text = in.text();
        m.mediaUrl = in.mediaUrl();
        m.fileName = in.fileName();
        m.createdAt = in.at();
        if (in.direction() == MessageDirection.OUT) {
            m.status = in.status() == null ? MessageStatus.SENT : in.status();
            m.authorName = in.fromApi() ? null : PHONE;
        } else {
            m.authorName = in.group() ? in.sender() : null;
        }
        return m;
    }

    /** Ответ из CRM: в очередь на отправку, уходит фоновым отправщиком. */
    public static Message outbound(long chatId, String text, Long authorId, String authorName, Instant now) {
        Message m = new Message();
        m.chatId = chatId;
        m.direction = MessageDirection.OUT;
        m.kind = "text";
        m.text = text;
        m.status = MessageStatus.PENDING;
        m.authorId = authorId;
        m.authorName = authorName;
        m.createdAt = now;
        m.nextAttemptAt = now;
        return m;
    }

    /**
     * Отправлено. Если вебхук о нашем же сообщении успел раньше ответа API, его статус уже
     * может быть «доставлено» — берём более поздний.
     */
    public void sent(String providerId, MessageStatus alreadyKnown) {
        attempts++;
        externalId = providerId;
        status = alreadyKnown != null && MessageStatus.SENT.canMoveTo(alreadyKnown) ? alreadyKnown : MessageStatus.SENT;
        nextAttemptAt = null;
        error = null;
    }

    /** Временная ошибка: следующая попытка через 2, 4, 8… секунд; после maxAttempts — FAILED. */
    public void retryLater(String reason, Instant now, int maxAttempts) {
        attempts++;
        error = trim(reason);
        if (attempts >= maxAttempts) {
            status = MessageStatus.FAILED;
            nextAttemptAt = null;
        } else {
            nextAttemptAt = now.plus(Duration.ofSeconds(1L << attempts));
        }
    }

    public void failed(String reason) {
        attempts++;
        error = trim(reason);
        status = MessageStatus.FAILED;
        nextAttemptAt = null;
    }

    public boolean applyStatus(MessageStatus next) {
        if (direction != MessageDirection.OUT || status == null || !status.canMoveTo(next)) {
            return false;
        }
        status = next;
        return true;
    }

    private static String trim(String s) {
        return s == null ? null : s.substring(0, Math.min(s.length(), 512));
    }

    public Long getId() {
        return id;
    }

    public Long getChatId() {
        return chatId;
    }

    public MessageDirection getDirection() {
        return direction;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getKind() {
        return kind;
    }

    public String getText() {
        return text;
    }

    public String getMediaUrl() {
        return mediaUrl;
    }

    public String getFileName() {
        return fileName;
    }

    public MessageStatus getStatus() {
        return status;
    }

    public String getAuthorName() {
        return authorName;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getError() {
        return error;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
