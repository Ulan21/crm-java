package kz.signtech.crm.lead;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeadRepository extends JpaRepository<Lead, Long>, JpaSpecificationExecutor<Lead> {

    @Override
    @EntityGraph(attributePaths = {"manager", "branch"})
    Page<Lead> findAll(Specification<Lead> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"manager", "branch", "client", "order"})
    Optional<Lead> findWithDetailsById(Long id);

    Optional<Lead> findByExternalId(String externalId);

    /**
     * Следующая заявка из очереди. FOR UPDATE SKIP LOCKED: если два менеджера нажали «Взять» одновременно,
     * второй не ждёт и не получает ту же заявку, а сразу берёт следующую.
     */
    @Query(value = """
            SELECT id FROM leads
            WHERE status = 'NEW' AND deleted_at IS NULL
              AND (:allBranches OR branch_id IS NULL OR branch_id = :branchId)
            ORDER BY created_at, id
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Long> lockNextInQueue(@Param("allBranches") boolean allBranches, @Param("branchId") Long branchId);

    @Query("""
            SELECT count(l) FROM Lead l
            WHERE l.status = kz.signtech.crm.lead.LeadStatus.NEW AND l.deletedAt IS NULL
              AND (:allBranches = TRUE OR l.branch IS NULL OR l.branch.id = :branchId)
            """)
    long queueSize(@Param("allBranches") boolean allBranches, @Param("branchId") Long branchId);
}
