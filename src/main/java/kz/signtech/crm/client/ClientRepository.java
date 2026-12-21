package kz.signtech.crm.client;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.domain.Specification;

public interface ClientRepository extends JpaRepository<Client, Long>, JpaSpecificationExecutor<Client> {

    Optional<Client> findByPhone(String phone);

    boolean existsByPhone(String phone);

    @Override
    @EntityGraph(attributePaths = "branch")
    Page<Client> findAll(Specification<Client> spec, Pageable pageable);
}
