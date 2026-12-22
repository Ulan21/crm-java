package kz.signtech.chat.chat;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatRepository extends JpaRepository<Chat, Long>, JpaSpecificationExecutor<Chat> {

    Optional<Chat> findByChannelIdAndExtChatId(long channelId, String extChatId);

    /** Чат под блокировкой: два вебхука одного клиента обрабатываются по очереди. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Chat c WHERE c.id = :id")
    Optional<Chat> lockById(@Param("id") long id);

    /** Ждут ответа дольше SLA, но не дольше суток (после — новое обращение), уведомления ещё нет. */
    @Query("""
            SELECT c FROM Chat c
            WHERE c.lastDirection = kz.signtech.chat.chat.MessageDirection.IN
              AND c.alertedAt IS NULL AND c.group = FALSE
              AND c.lastMessageAt <= :olderThan AND c.lastMessageAt > :newerThan
              AND (c.closedAt IS NULL OR c.lastMessageAt > c.closedAt)
            ORDER BY c.lastMessageAt
            """)
    List<Chat> waitingForAnswer(@Param("olderThan") Instant olderThan, @Param("newerThan") Instant newerThan);

    @Query("SELECT coalesce(sum(c.unread), 0) FROM Chat c WHERE c.managerId = :manager AND c.closedAt IS NULL")
    long unreadOf(@Param("manager") long managerId);
}
