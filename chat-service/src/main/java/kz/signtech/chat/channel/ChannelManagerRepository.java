package kz.signtech.chat.channel;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChannelManagerRepository extends JpaRepository<ChannelManager, ChannelManager.Key> {

    List<ChannelManager> findByChannelIdOrderByManagerId(long channelId);

    Optional<ChannelManager> findByChannelIdAndManagerId(long channelId, long managerId);

    boolean existsByChannelIdAndManagerIdAndInQueueTrue(long channelId, long managerId);

    @Modifying
    @Query("DELETE FROM ChannelManager m WHERE m.channelId = :channel")
    void deleteByChannel(@Param("channel") long channelId);
}
