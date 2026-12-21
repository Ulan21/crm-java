package kz.signtech.crm.lead;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.persistence.BaseEntity;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.order.Order;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

/** Заявка: «перезвоните мне», форма на сайте, вопрос по товару. Ещё не заказ. */
@Entity
@Audited
@Table(name = "leads")
public class Lead extends BaseEntity {

    @Column(name = "external_id", unique = true, length = 64)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SalesChannel source;

    @Column(name = "form_name")
    private String formName;

    private String name;

    @Column(nullable = false, length = 16)
    private String phone;

    private String email;

    @Column(name = "product_name")
    private String productName;

    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private LeadStatus status = LeadStatus.NEW;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Manager manager;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id")
    private Client client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(name = "taken_at")
    private Instant takenAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Lead() {
    }

    public Lead(SalesChannel source, String name, String phone, Branch branch) {
        this.source = source;
        this.name = name;
        this.phone = phone;
        this.branch = branch;
    }

    public void describe(String formName, String email, String productName, String message) {
        this.formName = formName;
        this.email = email;
        this.productName = productName;
        this.message = message;
    }

    public void linkExternal(String externalId) {
        this.externalId = externalId;
    }

    public void linkClient(Client client) {
        this.client = client;
    }

    /** Взять заявку в работу. */
    public void take(Manager manager, Instant now) {
        ensureNotDeleted();
        if (status != LeadStatus.NEW) {
            throw new BusinessException("lead_taken", "Заявку уже взяли в работу");
        }
        this.manager = manager;
        this.status = LeadStatus.IN_WORK;
        this.takenAt = now;
    }

    public void convert(Order order) {
        ensureNotDeleted();
        if (status != LeadStatus.IN_WORK) {
            throw new BusinessException("lead_not_in_work", "Сначала возьмите заявку в работу");
        }
        this.order = order;
        this.client = order.getClient();
        this.status = LeadStatus.CONVERTED;
    }

    public void reject() {
        ensureNotDeleted();
        if (status == LeadStatus.CONVERTED || status == LeadStatus.REJECTED) {
            throw new BusinessException("lead_closed", "Заявка уже закрыта");
        }
        this.status = LeadStatus.REJECTED;
    }

    /** Вернуть заявку в очередь (менеджер ушёл с линии). */
    public void release() {
        ensureNotDeleted();
        if (status != LeadStatus.IN_WORK) {
            throw new BusinessException("lead_not_in_work", "Вернуть в очередь можно только заявку в работе");
        }
        this.manager = null;
        this.takenAt = null;
        this.status = LeadStatus.NEW;
    }

    public void softDelete(Instant now) {
        ensureNotDeleted();
        this.deletedAt = now;
    }

    public void restore() {
        this.deletedAt = null;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    private void ensureNotDeleted() {
        if (deletedAt != null) {
            throw new BusinessException("lead_deleted", "Заявка в корзине");
        }
    }

    public String getExternalId() {
        return externalId;
    }

    public SalesChannel getSource() {
        return source;
    }

    public String getFormName() {
        return formName;
    }

    public String getName() {
        return name;
    }

    public String getPhone() {
        return phone;
    }

    public String getEmail() {
        return email;
    }

    public String getProductName() {
        return productName;
    }

    public String getMessage() {
        return message;
    }

    public LeadStatus getStatus() {
        return status;
    }

    public Manager getManager() {
        return manager;
    }

    public Branch getBranch() {
        return branch;
    }

    public Client getClient() {
        return client;
    }

    public Order getOrder() {
        return order;
    }

    public Instant getTakenAt() {
        return takenAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
