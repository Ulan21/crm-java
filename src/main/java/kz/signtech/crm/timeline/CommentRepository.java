package kz.signtech.crm.timeline;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface CommentRepository extends JpaRepository<Comment, Long> {

    @EntityGraph(attributePaths = "author")
    List<Comment> findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(EntityType type, Long entityId);
}
