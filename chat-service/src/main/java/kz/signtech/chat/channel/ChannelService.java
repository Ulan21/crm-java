package kz.signtech.chat.channel;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import kz.signtech.chat.common.ChatException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ChannelService {

    private final ChannelRepository channels;
    private final ChannelManagerRepository managers;

    public ChannelService(ChannelRepository channels, ChannelManagerRepository managers) {
        this.channels = channels;
        this.managers = managers;
    }

    public Channel get(long id) {
        return channels.findById(id)
                .orElseThrow(() -> new ChatException(HttpStatus.NOT_FOUND, "not_found", "Канал " + id + " не найден"));
    }

    public List<Channel> all() {
        return channels.findAll(org.springframework.data.domain.Sort.by("id"));
    }

    public List<ChannelManager> managersOf(long channelId) {
        return managers.findByChannelIdOrderByManagerId(channelId);
    }

    public Optional<ChannelManager> member(long channelId, long managerId) {
        return managers.findByChannelIdAndManagerId(channelId, managerId);
    }

    /** Менеджер стоит в очереди канала (активность сотрудника проверяет CRM при выдаче токена). */
    public boolean inQueue(long channelId, Long managerId) {
        return managerId != null && managers.existsByChannelIdAndManagerIdAndInQueueTrue(channelId, managerId);
    }

    /**
     * Следующий по кругу среди менеджеров канала в очереди: первый с id больше прошлого, иначе — с начала.
     * Вызывается внутри транзакции приёма сообщения; строка канала заблокирована до её конца.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ChannelManager> nextInQueue(long channelId) {
        Channel ch = channels.lockById(channelId).orElse(null);
        if (ch == null || !ch.isActive() || !ch.isAutoAssign()) {
            return Optional.empty();
        }
        List<ChannelManager> queue = managers.findByChannelIdOrderByManagerId(channelId).stream()
                .filter(ChannelManager::isInQueue)
                .sorted(Comparator.comparing(ChannelManager::getManagerId))
                .toList();
        if (queue.isEmpty()) {
            return Optional.empty();
        }
        long last = ch.getQueuePtr() == null ? 0 : ch.getQueuePtr();
        ChannelManager next = queue.stream().filter(m -> m.getManagerId() > last).findFirst().orElse(queue.getFirst());
        ch.advanceQueue(next.getManagerId());
        return Optional.of(next);
    }

    /** Состав канала целиком (как в CRM: PUT /chats/channels/{id}/managers). */
    @Transactional
    public List<ChannelManager> replaceManagers(long channelId, boolean autoAssign, List<ChannelManager> list) {
        get(channelId).setAutoAssign(autoAssign);
        managers.deleteByChannel(channelId);
        managers.flush();
        managers.saveAll(list);
        return managersOf(channelId);
    }
}
