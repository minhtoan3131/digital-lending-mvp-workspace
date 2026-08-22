package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * Loads the application graph only for an exact compound ownership match.
     *
     * <p>The query intentionally returns empty for both a missing application
     * and a wrong owner. This prevents callers from building a resource
     * enumeration response.</p>
     */
    @EntityGraph(attributePaths = "documents")
    Optional<LoanApplicationEntity> findByIdAndCustomerSubjectAndCifCode(
            UUID loanApplicationId,
            String customerSubject,
            String cifCode);


    /**
     * Executes a guarded UPDATE query on the loan application entity.
     * Increments the version and updates decision fields only if the ID,
     * status (PENDING_EVALUATION), and version match expected values.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE LoanApplicationEntity application
            SET application.applicationStatus = :newStatus,
                application.approvedAmount = :approvedAmount,
                application.updatedAt = :updatedAt,
                application.version = application.version + 1
            WHERE application.id = :applicationId
              AND application.applicationStatus = :pendingStatus
              AND application.version = :expectedVersion
            """)
    int applyUnderwritingDecision(
            @Param("applicationId") UUID applicationId,
            @Param("expectedVersion") long expectedVersion,
            @Param("pendingStatus") LoanApplicationStatus pendingStatus,
            @Param("newStatus") LoanApplicationStatus newStatus,
            @Param("approvedAmount") Long approvedAmount,
            @Param("updatedAt") Instant updatedAt);


}

