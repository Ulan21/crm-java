package kz.signtech.chat.channel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Линия WhatsApp. queuePtr — кто последним получил чат по кругу. */
@Entity
@Table(name = "channels")
public class Channel {

    @Id
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "auto_assign", nullable = false)
    private boolean autoAssign;

    @Column(name = "queue_ptr")
    private Long queuePtr;

    @Column(nullable = false)
    private boolean active;

    protected Channel() {
    }

    public void advanceQueue(long managerId) {
        queuePtr = managerId;
    }

    public void setAutoAssign(boolean autoAssign) {
        this.autoAssign = autoAssign;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Long getBranchId() {
        return branchId;
    }

    public boolean isAutoAssign() {
        return autoAssign;
    }

    public Long getQueuePtr() {
        return queuePtr;
    }

    public boolean isActive() {
        return active;
    }
}
