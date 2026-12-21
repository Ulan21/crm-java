package kz.signtech.crm.order;

import jakarta.persistence.criteria.Join;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.common.Phones;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.data.jpa.domain.Specification;

/** Фильтры списка заказов. Каждый — маленький кирпичик, сервис собирает из них запрос. */
final class OrderSpecs {

    private OrderSpecs() {
    }

    static Specification<Order> notDeleted() {
        return (root, q, cb) -> cb.isNull(root.get("deletedAt"));
    }

    static Specification<Order> deleted() {
        return (root, q, cb) -> cb.isNotNull(root.get("deletedAt"));
    }

    /** Менеджер видит только свой филиал (и заказы без филиала — их ещё никто не разобрал). */
    static Specification<Order> visibleTo(CurrentUser user) {
        if (user.allBranches()) {
            return Specification.unrestricted();
        }
        return (root, q, cb) -> cb.or(
                cb.isNull(root.get("branch")),
                cb.equal(root.get("branch").get("id"), user.branchId()));
    }

    static Specification<Order> statusIn(Set<OrderStatus> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return Specification.unrestricted();
        }
        return (root, q, cb) -> root.get("status").in(statuses);
    }

    static Specification<Order> managerIs(Long managerId) {
        return managerId == null ? Specification.unrestricted()
                : (root, q, cb) -> cb.equal(root.get("manager").get("id"), managerId);
    }

    static Specification<Order> unassigned(Boolean unassigned) {
        return Boolean.TRUE.equals(unassigned) ? (root, q, cb) -> cb.isNull(root.get("manager"))
                : Specification.unrestricted();
    }

    static Specification<Order> branchIs(Long branchId) {
        return branchId == null ? Specification.unrestricted()
                : (root, q, cb) -> cb.equal(root.get("branch").get("id"), branchId);
    }

    static Specification<Order> clientIs(Long clientId) {
        return clientId == null ? Specification.unrestricted()
                : (root, q, cb) -> cb.equal(root.get("client").get("id"), clientId);
    }

    static Specification<Order> createdBetween(Instant from, Instant to) {
        Specification<Order> spec = Specification.unrestricted();
        if (from != null) {
            spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            spec = spec.and((root, q, cb) -> cb.lessThan(root.get("createdAt"), to));
        }
        return spec;
    }

    /** Поиск по номеру заказа, имени или телефону клиента. */
    static Specification<Order> search(String text) {
        if (text == null || text.isBlank()) {
            return Specification.unrestricted();
        }
        String like = "%" + text.trim().toLowerCase(Locale.ROOT) + "%";
        var digits = Phones.searchDigits(text);
        return (root, q, cb) -> {
            Join<Order, Client> client = root.join("client");
            var byNumber = cb.like(cb.lower(root.get("number")), like);
            var byName = cb.like(cb.lower(client.get("fullName")), like);
            return digits.map(d -> cb.or(byNumber, byName, cb.like(client.get("phone"), "%" + d + "%")))
                    .orElseGet(() -> cb.or(byNumber, byName));
        };
    }
}
