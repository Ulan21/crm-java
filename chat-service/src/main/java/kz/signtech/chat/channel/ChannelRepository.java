package kz.signtech.chat.channel;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelRepository extends JpaRepository<Channel, Long> {

    /**
     * Канал с блокировкой строки: раздача по кругу читает и сдвигает queue_ptr.
     * В CRM это GET_LOCK — после того как один чат за секунду получил трёх ответственных подряд.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Channel c WHERE c.id = :id")
    Optional<Channel> lockById(@Param("id") long id);
}
