package kz.signtech.crm.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    /** Список: сразу подтягиваем клиента, менеджера и филиал одним запросом — без N+1. */
    @Override
    @EntityGraph(attributePaths = {"client", "manager", "branch"})
    Page<Order> findAll(Specification<Order> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"client", "manager", "branch", "items"})
    Optional<Order> findWithDetailsById(Long id);

    Optional<Order> findByExternalId(String externalId);

    @Query(value = "SELECT nextval('order_number_seq')", nativeQuery = true)
    long nextNumber();

    @Query("""
            SELECT count(o) AS ordersCount,
                   coalesce(sum(CASE WHEN o.status = kz.signtech.crm.order.OrderStatus.DONE THEN o.total END), 0) AS doneTotal,
                   max(o.createdAt) AS lastOrderAt
            FROM Order o
            WHERE o.client.id = :clientId AND o.deletedAt IS NULL
            """)
    ClientOrderStats clientStats(@Param("clientId") long clientId);

    @Query("""
            SELECT o.status AS status, count(o) AS count, coalesce(sum(o.total), 0) AS total
            FROM Order o
            WHERE o.deletedAt IS NULL
              AND o.createdAt >= :from AND o.createdAt < :to
              AND (:branchId IS NULL OR o.branch.id = :branchId)
            GROUP BY o.status
            """)
    List<StatusStats> statsByStatus(@Param("from") Instant from, @Param("to") Instant to,
            @Param("branchId") Long branchId);

    @Query("""
            SELECT m.id AS managerId, m.fullName AS managerName, count(o) AS doneCount, sum(o.total) AS doneTotal
            FROM Order o JOIN o.manager m
            WHERE o.deletedAt IS NULL AND o.status = kz.signtech.crm.order.OrderStatus.DONE
              AND o.createdAt >= :from AND o.createdAt < :to
              AND (:branchId IS NULL OR o.branch.id = :branchId)
            GROUP BY m.id, m.fullName
            ORDER BY sum(o.total) DESC
            """)
    List<ManagerStats> statsByManager(@Param("from") Instant from, @Param("to") Instant to,
            @Param("branchId") Long branchId);

    interface ClientOrderStats {
        long getOrdersCount();

        BigDecimal getDoneTotal();

        Instant getLastOrderAt();
    }

    interface StatusStats {
        OrderStatus getStatus();

        long getCount();

        BigDecimal getTotal();
    }

    interface ManagerStats {
        Long getManagerId();

        String getManagerName();

        long getDoneCount();

        BigDecimal getDoneTotal();
    }
}
