package kz.signtech.crm.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.envers.RevisionEntity;
import org.hibernate.envers.RevisionNumber;
import org.hibernate.envers.RevisionTimestamp;

/** Ревизия Envers: когда, кто (менеджер из JWT) и в рамках какого HTTP-запроса (X-Request-Id из gateway). */
@Entity
@Table(name = "revisions")
@RevisionEntity(RevisionAuthorListener.class)
public class Revision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @RevisionNumber
    private Long id;

    @RevisionTimestamp
    @Column(nullable = false)
    private long timestamp;

    @Column(name = "manager_id")
    private Long managerId;

    @Column(name = "request_id")
    private String requestId;

    public Long getId() {
        return id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public Long getManagerId() {
        return managerId;
    }

    public String getRequestId() {
        return requestId;
    }

    void setManagerId(Long managerId) {
        this.managerId = managerId;
    }

    void setRequestId(String requestId) {
        this.requestId = requestId;
    }
}
