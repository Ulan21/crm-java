package kz.signtech.crm.timeline;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface HistoryRepository extends JpaRepository<HistoryEntry, Long> {

    List<HistoryEntry> findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(EntityType type, Long entityId);
}
