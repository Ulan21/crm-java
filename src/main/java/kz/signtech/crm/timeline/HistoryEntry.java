package kz.signtech.crm.timeline;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Запись журнала: кто, когда и что сделал с заказом/заявкой/клиентом. Только добавляется, не меняется. */
@Entity
@Table(name = "history")
public class HistoryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false)
    private EntityType entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(nullable = false)
    private String action;

    private String details;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected HistoryEntry() {
    }

    public HistoryEntry(EntityType entityType, Long entityId, Long actorId, String action, String details, Instant at) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.actorId = actorId;
        this.action = action;
        this.details = details;
        this.createdAt = at;
    }

    public Long getId() {
        return id;
    }

    public EntityType getEntityType() {
        return entityType;
    }

    public Long getEntityId() {
        return entityId;
    }

    public Long getActorId() {
        return actorId;
    }

    public String getAction() {
        return action;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
