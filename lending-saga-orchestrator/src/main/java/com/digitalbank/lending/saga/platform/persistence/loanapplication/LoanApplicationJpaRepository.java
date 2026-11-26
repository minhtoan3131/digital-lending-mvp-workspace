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
 * Repository for loan application entities. The entity graph loads document relations, so lazy
 * entities stay inside the persistence boundary.
 */
interface LoanApplicationJpaRepository extends JpaRepository<LoanApplicationEntity, UUID> {

    @Override
    @EntityGraph(attributePaths = "documents")
    Optional<LoanApplicationEntity> findById(UUID id);

    /**
     * Returns empty for both a missing application and a wrong owner, so callers cannot enumerate
     * resources.
     */
    @EntityGraph(attributePaths = "documents")
    Optional<LoanApplicationEntity> findByIdAndCustomerSubjectAndCifCode(
            UUID loanApplicationId,
            String customerSubject,
            String cifCode);

    /**
     * Applies a decision only if the ID, the PENDING_EVALUATION status and the version all match.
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

    /**
     * Applies the first contract signature with ownership, state, unsigned and version guards.
     * It returns the affected row count. Zero means a guard no longer matches. It does not say
     * which one.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE LoanApplicationEntity application
        SET application.contractSigned = true,
            application.contractVersion = :contractVersion,
            application.contractSignedAt = :signedAt,
            application.updatedAt = :signedAt,
            application.version = application.version + 1
        WHERE application.id = :applicationId
          AND application.customerSubject = :customerSubject
          AND application.cifCode = :cifCode
          AND application.applicationStatus = :approvedStatus
          AND application.contractSigned = false
          AND application.version = :expectedVersion
        """)
    int applyContractSignature(
            @Param("applicationId") UUID applicationId,
            @Param("customerSubject") String customerSubject,
            @Param("cifCode") String cifCode,
            @Param("approvedStatus") LoanApplicationStatus approvedStatus,
            @Param("expectedVersion") long expectedVersion,
            @Param("contractVersion") String contractVersion,
            @Param("signedAt") Instant signedAt);

    /**
     * Starts disbursement with ID, version, APPROVED status and signed contract guards. It returns
     * the affected row count. Zero means a guard no longer matches. It does not say which one.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE LoanApplicationEntity application
        SET application.applicationStatus = :disbursingStatus,
            application.updatedAt = :startedAt,
            application.version = application.version + 1
        WHERE application.id = :applicationId
          AND application.applicationStatus = :approvedStatus
          AND application.contractSigned = true
          AND application.version = :expectedVersion
        """)
    int startDisbursement(
            @Param("applicationId") UUID applicationId,
            @Param("expectedVersion") long expectedVersion,
            @Param("approvedStatus") LoanApplicationStatus approvedStatus,
            @Param("disbursingStatus") LoanApplicationStatus disbursingStatus,
            @Param("startedAt") Instant startedAt);

    /**
     * Fails disbursement with ID, DISBURSING status and version guards. It returns the affected
     * row count. Zero means a guard no longer matches. It does not say which one.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE LoanApplicationEntity application
        SET application.applicationStatus = :failedStatus,
            application.updatedAt = :failedAt,
            application.version = application.version + 1
        WHERE application.id = :applicationId
          AND application.applicationStatus = :disbursingStatus
          AND application.version = :expectedVersion
        """)
    int failDisbursement(
            @Param("applicationId") UUID applicationId,
            @Param("expectedVersion") long expectedVersion,
            @Param("disbursingStatus") LoanApplicationStatus disbursingStatus,
            @Param("failedStatus") LoanApplicationStatus failedStatus,
            @Param("failedAt") Instant failedAt);

    /**
     * Completes disbursement with ID, DISBURSING status and version guards. It returns the
     * affected row count. Zero means a guard no longer matches. It does not say which one.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE LoanApplicationEntity application
        SET application.applicationStatus = :disbursedStatus,
            application.updatedAt = :completedAt,
            application.version = application.version + 1
        WHERE application.id = :applicationId
          AND application.applicationStatus = :disbursingStatus
          AND application.version = :expectedVersion
        """)
    int completeDisbursement(
            @Param("applicationId") UUID applicationId,
            @Param("expectedVersion") long expectedVersion,
            @Param("disbursingStatus") LoanApplicationStatus disbursingStatus,
            @Param("disbursedStatus") LoanApplicationStatus disbursedStatus,
            @Param("completedAt") Instant completedAt);


}

