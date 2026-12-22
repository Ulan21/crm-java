package kz.signtech.chat.chat;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import kz.signtech.chat.ChatProperties;
import kz.signtech.chat.channel.Channel;
import kz.signtech.chat.channel.ChannelManager;
import kz.signtech.chat.channel.ChannelService;
import kz.signtech.chat.chat.ChatDtos.ChatDto;
import kz.signtech.chat.chat.ChatDtos.MessageDto;
import kz.signtech.chat.chat.ChatDtos.PageDto;
import kz.signtech.chat.common.ChatException;
import kz.signtech.chat.common.Settings;
import kz.signtech.chat.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatRepository chats;
    private final MessageRepository messages;
    private final ChannelService channels;
    private final Settings settings;
    private final ChatProperties props;
    private final MeterRegistry metrics;
    private final Clock clock;

    public ChatService(ChatRepository chats, MessageRepository messages, ChannelService channels, Settings settings,
            ChatProperties props, MeterRegistry metrics, Clock clock) {
        this.chats = chats;
        this.messages = messages;
        this.channels = channels;
        this.settings = settings;
        this.props = props;
        this.metrics = metrics;
        this.clock = clock;
    }

    // ---------- Вебхук ----------

    /**
     * Сообщение из вебхука. Повтор (ChatApp шлёт событие дважды) и эхо нашего же ответа
     * распознаём по id сообщения: у известного только обновляем статус.
     *
     * @return true — новое сообщение
     */
    @Transactional
    public boolean receive(long channelId, IncomingMessage in) {
        if (in.externalId() != null) {
            Optional<Message> known = messages.findByExternalId(in.externalId());
            if (known.isPresent()) {
                known.get().applyStatus(in.status());
                metrics.counter("chat.webhook.duplicates").increment();
                return false;
            }
        }
        Instant now = now();
        Chat chat = chats.findByChannelIdAndExtChatId(channelId, in.extChatId())
                .flatMap(c -> chats.lockById(c.getId()))
                .orElseGet(() -> chats.saveAndFlush(new Chat(channelId, in.extChatId(), in.group(), now)));
        messages.save(Message.fromWebhook(chat.getId(), in));
        String name = in.direction() == MessageDirection.IN && !in.group() ? in.contactName() : null;
        chat.messageAdded(in.direction(), preview(in), in.at(), name, in.group() ? null : in.phone());
        if (in.direction() == MessageDirection.IN && !in.group() && !props.isEmployee(in.phone())) {
            noteInbound(chat, now);
        }
        metrics.counter("chat.messages", "direction", in.direction().name()).increment();
        return true;
    }

    /**
     * Правила боевой CRM для сообщения клиента:
     * <ul>
     *   <li>молчал 24 рабочих часа (без сб/вс) — новое обращение, чат раздаётся по очереди заново;</li>
     *   <li>чат был закрыт — переоткрываем; за прежним менеджером он остаётся, только если клиент
     *       написал в течение 6 часов после закрытия и менеджер всё ещё в очереди канала;</li>
     *   <li>ничейный чат — следующему по кругу.</li>
     * </ul>
     */
    private void noteInbound(Chat chat, Instant now) {
        Instant prev = chat.getLastInboundAt();
        Long owner = chat.getManagerId();
        boolean expired = prev != null
                && SessionRules.withoutWeekends(prev, now).compareTo(Duration.ofHours(props.sessionHours())) >= 0;
        boolean reassign = expired;
        if (chat.isClosed()) {
            reassign = reassign || Duration.between(chat.getClosedAt(), now).compareTo(props.reopenKeep()) > 0
                    || !channels.inQueue(chat.getChannelId(), owner);
        }
        chat.inboundSession(now);
        if (owner == null || reassign) {
            channels.nextInQueue(chat.getChannelId()).ifPresent(m -> {
                chat.assign(m.getManagerId(), m.getManagerName());
                log.info("Чат #{}: {} — {}", chat.getId(), owner == null ? "автораспределение" : "новое обращение",
                        m.getManagerName());
            });
        }
    }

    @Transactional
    public void applyStatus(String externalId, MessageStatus status) {
        if (externalId != null && status != null) {
            messages.findByExternalId(externalId).ifPresent(m -> m.applyStatus(status));
        }
    }

    // ---------- Менеджер ----------

    /** Список: закрытые скрыты (пока клиент снова не напишет), если не просят явно. */
    public PageDto<ChatDto> list(Boolean mine, Long channelId, String q, boolean withClosed, Pageable pageable,
            CurrentUser user) {
        Specification<Chat> spec = visibleTo(user);
        if (!withClosed) {
            spec = spec.and((root, query, cb) -> cb.isNull(root.get("closedAt")));
        }
        if (Boolean.TRUE.equals(mine)) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("managerId"), user.id()));
        }
        if (channelId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("channelId"), channelId));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            String digits = q.replaceAll("\\D", "");
            spec = spec.and((root, query, cb) -> digits.length() >= 4
                    ? cb.or(cb.like(cb.lower(root.get("contactName")), like), cb.like(root.get("phone"), "%" + digits + "%"))
                    : cb.like(cb.lower(root.get("contactName")), like));
        }
        Page<Chat> page = chats.findAll(spec, pageable);
        Map<Long, String> names = channelNames();
        Instant now = now();
        return new PageDto<>(page.getContent().stream().map(c -> toDto(c, names, now)).toList(), page.getNumber(),
                page.getSize(), page.getTotalElements());
    }

    public ChatDto get(long id, CurrentUser user) {
        return toDto(visible(id, user), channelNames(), now());
    }

    public List<MessageDto> messages(long id, Long before, int limit, CurrentUser user) {
        visible(id, user);
        return messages.latest(id, before, Limit.of(Math.clamp(limit, 1, 200))).reversed().stream()
                .map(ChatService::toDto).toList();
    }

    public long unreadTotal(CurrentUser user) {
        return chats.unreadOf(user.id());
    }

    /**
     * Ответ клиенту. Окна 24 часов нет: ChatApp — обычный WhatsApp, писать можно когда угодно.
     * Сообщение ставится в очередь отправки — менеджер не ждёт ChatApp, сбой сети ответ не теряет.
     */
    @Transactional
    public MessageDto send(long id, String text, CurrentUser user) {
        Chat chat = manageable(id, user, "Чат назначен другому менеджеру — писать в него может только он");
        if (chat.isGroup()) {
            throw ChatException.conflict("group", "В группы из CRM не пишем");
        }
        Instant now = now();
        String body = text.strip();
        Message m = messages.save(Message.outbound(chat.getId(), body, user.id(), user.name(), now));
        chat.messageAdded(MessageDirection.OUT, body, now, null, null);
        return toDto(m);
    }

    /** Взять свободный чат, передать свой другому, снять ответственного. Чужой — только руководитель. */
    @Transactional
    public ChatDto assign(long id, Long managerId, CurrentUser user) {
        Chat chat = manageable(id, user,
                "Чат назначен другому менеджеру — передать его может только он или администратор");
        if (managerId == null) {
            chat.assign(null, null);
        } else if (managerId == user.id()) {
            chat.assign(user.id(), user.name());
        } else {
            ChannelManager target = channels.member(chat.getChannelId(), managerId)
                    .orElseThrow(() -> ChatException.conflict("not_member", "Сотрудник не подключён к этому каналу"));
            chat.assign(target.getManagerId(), target.getManagerName());
        }
        return toDto(chat, channelNames(), now());
    }

    /** Закрыть обращение. Клиенту уходит сообщение о завершении из настроек, если не silent. */
    @Transactional
    public ChatDto close(long id, boolean silent, CurrentUser user) {
        Chat chat = manageable(id, user, "Закрыть чат может только ответственный менеджер");
        Instant now = now();
        chat.close(now);
        if (!silent && !chat.isGroup()) {
            closeText().ifPresent(text -> {
                String name = chat.getContactName() == null ? "" : chat.getContactName().strip();
                messages.save(Message.outbound(chat.getId(), text.replace("{name}", name), null,
                        Message.CLOSE_MARKER, now));
                chat.closeMessageSent(now);
            });
        }
        return toDto(chat, channelNames(), now);
    }

    @Transactional
    public ChatDto markRead(long id, CurrentUser user) {
        Chat chat = visible(id, user);
        if (chat.isOwnedBy(user.id()) || chat.getManagerId() == null) {
            chat.markRead();
        }
        return toDto(chat, channelNames(), now());
    }

    public ChatDtos.CloseMessageSettings closeMessageSettings() {
        return new ChatDtos.CloseMessageSettings("1".equals(settings.get("chat_close_enabled").orElse("0")),
                settings.get("chat_close_text").orElse(""));
    }

    @Transactional
    public ChatDtos.CloseMessageSettings updateCloseMessage(ChatDtos.CloseMessageSettings s, CurrentUser user) {
        if (!user.isHead()) {
            throw ChatException.forbidden("Менять сообщение о завершении может только руководитель");
        }
        settings.put("chat_close_enabled", s.enabled() ? "1" : "0");
        settings.put("chat_close_text", s.text() == null ? "" : s.text().strip());
        return closeMessageSettings();
    }

    // ---------- Внутреннее ----------

    private Optional<String> closeText() {
        if (!"1".equals(settings.get("chat_close_enabled").orElse("0"))) {
            return Optional.empty();
        }
        return settings.get("chat_close_text").map(String::strip).filter(t -> !t.isEmpty());
    }

    /** Менеджер видит чаты каналов, к которым подключён; руководитель — все. */
    private Chat visible(long id, CurrentUser user) {
        return chats.findById(id)
                .filter(c -> user.isHead() || channels.member(c.getChannelId(), user.id()).isPresent())
                .orElseThrow(() -> ChatException.notFound(id));
    }

    /** Действия с чатом: свободный или свой — менеджер; чужой — руководитель. */
    private Chat manageable(long id, CurrentUser user, String denied) {
        visible(id, user);
        Chat chat = chats.lockById(id).orElseThrow(() -> ChatException.notFound(id));
        if (!user.isHead() && chat.getManagerId() != null && !chat.isOwnedBy(user.id())) {
            throw ChatException.forbidden(denied);
        }
        return chat;
    }

    private Specification<Chat> visibleTo(CurrentUser user) {
        if (user.isHead()) {
            return Specification.unrestricted();
        }
        Set<Long> mine = channels.all().stream()
                .filter(ch -> channels.member(ch.getId(), user.id()).isPresent())
                .map(Channel::getId).collect(Collectors.toSet());
        return (root, q, cb) -> mine.isEmpty() ? cb.disjunction() : root.get("channelId").in(mine);
    }

    private Map<Long, String> channelNames() {
        return channels.all().stream().collect(Collectors.toMap(Channel::getId, Channel::getName));
    }

    private ChatDto toDto(Chat c, Map<Long, String> names, Instant now) {
        boolean waiting = c.getLastDirection() == MessageDirection.IN && !c.isClosed() && !c.isGroup()
                && c.getLastMessageAt() != null
                && Duration.between(c.getLastMessageAt(), now).compareTo(props.answerSla()) >= 0;
        return new ChatDto(c.getId(), c.getChannelId(), names.get(c.getChannelId()), c.getExtChatId(), c.isGroup(),
                c.getPhone(), c.getContactName(), c.getManagerId(), c.getManagerName(), c.getUnread(),
                c.getLastMessage(), c.getLastDirection(), c.getLastMessageAt(), c.getLastInboundAt(), c.isClosed(),
                waiting);
    }

    static MessageDto toDto(Message m) {
        return new MessageDto(m.getId(), m.getDirection(), m.getKind(), m.getText(), m.getMediaUrl(),
                m.getFileName(), m.getStatus(), m.getAuthorName(), m.getError(), m.getCreatedAt());
    }

    /** Превью в списке чатов, как в CRM: текст или «📷 Фото»; в группе — с именем автора. */
    static String preview(IncomingMessage in) {
        String label = switch (in.kind()) {
            case "image" -> "📷 Фото";
            case "video" -> "🎥 Видео";
            case "audio" -> "🎤 Голосовое";
            case "document" -> "📎 " + (in.fileName() == null || in.fileName().isBlank() ? "Файл" : in.fileName());
            default -> "";
        };
        String p = in.text() == null || in.text().isEmpty() ? label : in.text();
        if (in.group() && in.sender() != null && in.direction() == MessageDirection.IN) {
            p = in.sender() + ": " + p;
        }
        return p;
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
