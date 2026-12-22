package kz.signtech.chat.channel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

@Entity
@Table(name = "channel_managers")
@IdClass(ChannelManager.Key.class)
public class ChannelManager {

    @Id
    @Column(name = "channel_id")
    private Long channelId;

    @Id
    @Column(name = "manager_id")
    private Long managerId;

    @Column(name = "manager_name", nullable = false)
    private String managerName;

    @Column(name = "in_queue", nullable = false)
    private boolean inQueue;

    protected ChannelManager() {
    }

    public ChannelManager(long channelId, long managerId, String managerName, boolean inQueue) {
        this.channelId = channelId;
        this.managerId = managerId;
        this.managerName = managerName;
        this.inQueue = inQueue;
    }

    public Long getChannelId() {
        return channelId;
    }

    public Long getManagerId() {
        return managerId;
    }

    public String getManagerName() {
        return managerName;
    }

    public boolean isInQueue() {
        return inQueue;
    }

    public record Key(Long channelId, Long managerId) implements Serializable {

        public Key() {
            this(null, null);
        }
    }
}
