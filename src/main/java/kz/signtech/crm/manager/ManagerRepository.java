package kz.signtech.crm.manager;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManagerRepository extends JpaRepository<Manager, Long> {

    Optional<Manager> findByLoginIgnoreCase(String login);

    boolean existsByLoginIgnoreCase(String login);

    @EntityGraph(attributePaths = {"branch", "role"})
    List<Manager> findAllByOrderByFullNameAsc();
}
