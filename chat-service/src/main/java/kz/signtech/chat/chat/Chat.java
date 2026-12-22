package kz.signtech.chat.chat;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * Чат с клиентом в канале. Один на клиента: «закрыт» — значит менеджер завершил обращение,
 * чат пропадает из списка до нового сообщения клиента.
 */
@Entity
@Table(name = "chats")
public class Chat {

    private static final int PREVIEW = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "channel_id", nullable = false)
    private Long channelId;

    @Column(name = "ext_chat_id", nullable = false)
    private String extChatId;

    @Column(name = "is_group", nullable = false)
    private boolean group;

    private String phone;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "manager_id")
    private Long managerId;

    @Column(name = "manager_name")
    private String managerName;

    @Column(nullable = false)
    private int unread;

    @Column(name = "last_inbound_at")
    private Instant lastInboundAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "close_msg_sent_at")
    private Instant closeMsgSentAt;

    @Column(name = "alerted_at")
    private Instant alertedAt;

    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    @Column(name = "last_message")
    private String lastMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_direction")
    private MessageDirection lastDirection;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Chat() {
    }

    public Chat(long channelId, String extChatId, boolean group, Instant now) {
        this.channelId = channelId;
        this.extChatId = extChatId;
        this.group = group;
        this.createdAt = now;
    }

    /** Новое сообщение в ленте чата (любого направления). Устаревшее по времени не перебивает превью. */
    public void messageAdded(MessageDirection direction, String preview, Instant at, String name, String phone) {
        if (name != null && !name.isBlank()) {
            contactName = name;
        }
        if (phone != null && !phone.isBlank()) {
            this.phone = phone;
        }
        if (lastMessageAt == null || !at.isBefore(lastMessageAt)) {
            lastMessageAt = at;
            lastMessage = preview == null ? "" : preview.length() > PREVIEW ? preview.substring(0, PREVIEW) : preview;
            lastDirection = direction;
        }
        if (direction == MessageDirection.IN) {
            unread++;
        } else {
            // ответили клиенту: непрочитанного нет, ожидание закончилось
            unread = 0;
            alertedAt = null;
        }
    }

    /** Клиент написал: чат снова открыт. */
    public void inboundSession(Instant now) {
        lastInboundAt = lastInboundAt == null || now.isAfter(lastInboundAt) ? now : lastInboundAt;
        closedAt = null;
    }

    public void assign(Long manager, String name) {
        managerId = manager;
        managerName = manager == null ? null : name;
    }

    /**
     * Закрыть. Отметка — не раньше последнего входящего: иначе «спасибо», пришедшее за секунду
     * до закрытия, тут же переоткрыло бы чат.
     */
    public void close(Instant now) {
        closedAt = lastInboundAt != null && lastInboundAt.isAfter(now) ? lastInboundAt : now;
        unread = 0;
        alertedAt = null;
    }

    public void closeMessageSent(Instant at) {
        closeMsgSentAt = at;
    }

    public void markRead() {
        unread = 0;
    }

    public void alerted(Instant now) {
        alertedAt = now;
    }

    public boolean isClosed() {
        return closedAt != null;
    }

    public boolean isOwnedBy(long manager) {
        return managerId != null && managerId == manager;
    }

    public Long getId() {
        return id;
    }

    public Long getChannelId() {
        return channelId;
    }

    public String getExtChatId() {
        return extChatId;
    }

    public boolean isGroup() {
        return group;
    }

    public String getPhone() {
        return phone;
    }

    public String getContactName() {
        return contactName;
    }

    public Long getManagerId() {
        return managerId;
    }

    public String getManagerName() {
        return managerName;
    }

    public int getUnread() {
        return unread;
    }

    public Instant getLastInboundAt() {
        return lastInboundAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getAlertedAt() {
        return alertedAt;
    }

    public Instant getLastMessageAt() {
        return lastMessageAt;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    public MessageDirection getLastDirection() {
        return lastDirection;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
