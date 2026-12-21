package kz.signtech.crm.order;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.persistence.BaseEntity;
import kz.signtech.crm.manager.Manager;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

/**
 * Заказ. Все изменения состояния — через методы сущности, которые проверяют правила
 * (переходы статусов, редактируемость состава). Сеттеров для статуса и суммы нет.
 */
@Entity
@Audited
@Table(name = "orders")
public class Order extends BaseEntity {

    @Column(nullable = false, unique = true, length = 32)
    private String number;

    /** ID заказа во внешней системе (сайт, приложение) — защита от дублей при повторном вебхуке. */
    @Column(name = "external_id", unique = true, length = 64)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SalesChannel source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private OrderStatus status = OrderStatus.NEW;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id")
    private Client client;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Manager manager;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_type", nullable = false, length = 16)
    private DeliveryType deliveryType = DeliveryType.PICKUP;

    private String address;

    @Column(name = "customer_comment")
    private String customerComment;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(nullable = false)
    private boolean paid;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
    }

    public Order(String number, SalesChannel source, Client client, Branch branch) {
        this.number = number;
        this.source = source;
        this.client = client;
        this.branch = branch;
    }

    // --- Поведение ---

    public void changeStatus(OrderStatus next) {
        ensureNotDeleted();
        if (status == next) {
            return;
        }
        if (!status.canMoveTo(next)) {
            throw new BusinessException("bad_transition",
                    "Нельзя перевести заказ из «" + status.label() + "» в «" + next.label() + "»");
        }
        if (next == OrderStatus.DONE && !paid) {
            throw new BusinessException("not_paid", "Заказ не оплачен — завершить нельзя");
        }
        if (next != OrderStatus.CANCELLED && next != OrderStatus.NEW && items.isEmpty()) {
            throw new BusinessException("empty_order", "В заказе нет позиций");
        }
        this.status = next;
    }

    public void replaceItems(List<OrderItem> newItems) {
        ensureNotDeleted();
        if (!status.itemsEditable()) {
            throw new BusinessException("items_locked", "Состав заказа в статусе «" + status.label() + "» менять нельзя");
        }
        items.clear();
        for (OrderItem item : newItems) {
            item.attach(this, items.size() + 1);
            items.add(item);
        }
        total = items.stream().map(OrderItem::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void assignTo(Manager manager) {
        ensureNotDeleted();
        this.manager = manager;
    }

    public void markPaid(boolean paid) {
        ensureNotDeleted();
        if (status == OrderStatus.CANCELLED) {
            throw new BusinessException("order_cancelled", "Заказ отменён");
        }
        this.paid = paid;
    }

    public void updateDelivery(DeliveryType type, String address, String customerComment) {
        ensureNotDeleted();
        if (status.isFinal()) {
            throw new BusinessException("order_closed", "Заказ закрыт — изменения запрещены");
        }
        if (type != DeliveryType.PICKUP && (address == null || address.isBlank())) {
            throw new BusinessException("address_required", "Для доставки нужен адрес");
        }
        this.deliveryType = type;
        this.address = address;
        this.customerComment = customerComment;
    }

    public void moveToBranch(Branch branch) {
        ensureNotDeleted();
        this.branch = branch;
    }

    public void linkExternal(String externalId) {
        this.externalId = externalId;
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
            throw new BusinessException("order_deleted", "Заказ в корзине — сначала восстановите его");
        }
    }

    // --- Геттеры ---

    public String getNumber() {
        return number;
    }

    public String getExternalId() {
        return externalId;
    }

    public SalesChannel getSource() {
        return source;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Client getClient() {
        return client;
    }

    public Manager getManager() {
        return manager;
    }

    public Branch getBranch() {
        return branch;
    }

    public DeliveryType getDeliveryType() {
        return deliveryType;
    }

    public String getAddress() {
        return address;
    }

    public String getCustomerComment() {
        return customerComment;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public boolean isPaid() {
        return paid;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
