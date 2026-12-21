package kz.signtech.crm.audit;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.stream.Collectors;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerRepository;
import kz.signtech.crm.order.Order;
import kz.signtech.crm.order.OrderItem;
import kz.signtech.crm.order.OrderService;
import kz.signtech.crm.security.CurrentUser;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * История версий заказа из Hibernate Envers: снимок заказа и его позиций на каждой ревизии
 * плюс список изменений относительно предыдущей версии — «что было до и после».
 * Ручной журнал (history) говорит «сменили статус», Envers — каким был весь заказ в тот момент.
 */
@Service
public class OrderRevisions {

    private final EntityManager em;
    private final OrderService orders;
    private final ManagerRepository managers;

    OrderRevisions(EntityManager em, OrderService orders, ManagerRepository managers) {
        this.em = em;
        this.orders = orders;
        this.managers = managers;
    }

    @Transactional(readOnly = true)
    public List<OrderRevisionDto> of(long orderId, CurrentUser user) {
        orders.checkVisible(orderId, user);
        var reader = AuditReaderFactory.get(em);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = reader.createQuery()
                .forRevisionsOfEntity(Order.class, false, true)
                .add(AuditEntity.id().eq(orderId))
                .addOrder(AuditEntity.revisionNumber().asc())
                .getResultList();

        // имена сотрудников одним запросом: авторы ревизий и ответственные в снимках
        Map<Long, String> names = managers.findAll().stream()
                .collect(Collectors.toMap(Manager::getId, Manager::getFullName));
        List<OrderRevisionDto> result = new ArrayList<>();
        Snapshot previous = null;
        for (Object[] row : rows) {
            Order order = (Order) row[0];
            Revision rev = (Revision) row[1];
            RevisionType type = (RevisionType) row[2];

            @SuppressWarnings("unchecked")
            List<OrderItem> items = reader.createQuery()
                    .forEntitiesAtRevision(OrderItem.class, rev.getId())
                    .add(AuditEntity.relatedId("order").eq(orderId))
                    .addOrder(AuditEntity.property("position").asc())
                    .getResultList();

            Snapshot current = Snapshot.of(order, items, names);
            result.add(new OrderRevisionDto(rev.getId(), Instant.ofEpochMilli(rev.getTimestamp()), rev.getManagerId(),
                    names.get(rev.getManagerId()), rev.getRequestId(), type.name(), current, current.diff(previous)));
            previous = current;
        }
        return result;
    }

    public record OrderRevisionDto(Long revision, Instant at, Long authorId, String authorName, String requestId,
            String type,
            Snapshot snapshot, List<String> changes) {
    }

    /** Состояние заказа на момент ревизии. */
    public record Snapshot(String status, String statusLabel, BigDecimal total, boolean paid, Long managerId,
            String managerName, Long branchId, String deliveryType, String address, boolean deleted,
            List<ItemSnapshot> items) {

        static Snapshot of(Order o, List<OrderItem> items, Map<Long, String> names) {
            Long managerId = o.getManager() == null ? null : o.getManager().getId();
            return new Snapshot(o.getStatus().name(), o.getStatus().label(), o.getTotal(), o.isPaid(),
                    managerId, names.get(managerId),
                    o.getBranch() == null ? null : o.getBranch().getId(),
                    o.getDeliveryType().name(), o.getAddress(), o.getDeletedAt() != null,
                    items.stream().map(i -> new ItemSnapshot(i.getName(), i.getPrice(), i.getQuantity())).toList());
        }

        /** Человекочитаемые изменения: «Статус: NEW → PROCESSING». */
        List<String> diff(Snapshot before) {
            List<String> changes = new ArrayList<>();
            if (before == null) {
                changes.add("Создан");
                return changes;
            }
            field(changes, "Статус", before.statusLabel, statusLabel);
            if (before.total.compareTo(total) != 0) {
                changes.add("Сумма: " + before.total + " → " + total);
            }
            field(changes, "Оплачен", before.paid ? "да" : "нет", paid ? "да" : "нет");
            field(changes, "Ответственный", before.managerName, managerName);
            field(changes, "Филиал", before.branchId, branchId);
            field(changes, "Доставка", before.deliveryType, deliveryType);
            field(changes, "Адрес", before.address, address);
            field(changes, "В корзине", before.deleted ? "да" : "нет", deleted ? "да" : "нет");
            if (!before.items.equals(items)) {
                changes.add("Состав: " + before.items.size() + " поз. → " + items.size() + " поз.");
            }
            return changes;
        }

        private static void field(List<String> changes, String name, Object before, Object after) {
            if (!Objects.equals(before, after)) {
                changes.add(name + ": " + (before == null ? "—" : before) + " → " + (after == null ? "—" : after));
            }
        }
    }

    /** BigDecimal сравниваем без учёта масштаба: 100 и 100.00 — одно и то же. */
    public record ItemSnapshot(String name, BigDecimal price, BigDecimal quantity) {

        @Override
        public boolean equals(Object o) {
            return o instanceof ItemSnapshot other && Objects.equals(name, other.name)
                    && price.compareTo(other.price) == 0 && quantity.compareTo(other.quantity) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(name, price.stripTrailingZeros(), quantity.stripTrailingZeros());
        }
    }
}
