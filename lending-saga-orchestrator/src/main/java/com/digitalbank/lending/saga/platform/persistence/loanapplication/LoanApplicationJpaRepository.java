package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for loan application persistence entities.
 *
 * <p>The entity graph loads document relations before the adapter maps the
 * result. This keeps lazy JPA entities inside the persistence boundary.</p>
 */
interface LoanApplicationJpaRepository extends JpaRepository<LoanApplicationEntity, UUID> {

    @Override
    @EntityGraph(attributePaths = "documents")
    Optional<LoanApplicationEntity> findById(UUID id);
}

