package kz.signtech.chat.chat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageRepository extends JpaRepository<Message, Long> {

    Optional<Message> findByExternalId(String externalId);

    @Query("""
            SELECT m FROM Message m
            WHERE m.chatId = :chat AND (:before IS NULL OR m.id < :before)
            ORDER BY m.id DESC
            """)
    List<Message> latest(@Param("chat") long chatId, @Param("before") Long before, Limit limit);

    /** Исходящие, которые пора отправить. SKIP LOCKED — несколько экземпляров не отправят одно дважды. */
    @Query(value = """
            SELECT * FROM messages
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Message> lockDue(@Param("now") Instant now, @Param("limit") int limit);
}
