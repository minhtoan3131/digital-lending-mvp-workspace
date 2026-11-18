package com.digitalbank.lending.saga.platform.persistence.underwriting;

import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingStep;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA form of the "underwriting_execution" table. It converts to and from the domain model.
 */
@Entity
@Table(name = "underwriting_execution")
class UnderwritingExecutionEntity extends BaseJpaEntity {

    @Column(name = "loan_application_id", nullable = false, unique = true)
    private UUID loanApplicationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_status", nullable = false, length = 32)
    private UnderwritingExecutionStatus executionStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_step", nullable = false, length = 16)
    private UnderwritingStep currentStep;

    @Column(name = "correlation_id", nullable = false)
    private UUID correlationId;

    @Column(name = "lease_owner", length = 128)
    private String leaseOwner;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount;

    @Column(name = "last_outcome_category", length = 32)
    private String lastOutcomeCategory;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;


    protected UnderwritingExecutionEntity() {
        // Required by JPA.
    }

    private UnderwritingExecutionEntity(UnderwritingExecution execution) {
        super(execution.underwritingExecutionId(), execution.createdAt());
        if (execution.version() != 0) {
            throw new IllegalArgumentException("New underwriting execution version must be zero");
        }
        applyValues(execution);
    }

    static UnderwritingExecutionEntity create(UnderwritingExecution execution) {
        if (execution == null) {
            throw new IllegalArgumentException("execution must not be null");
        }
        return new UnderwritingExecutionEntity(execution);
    }

    /**
     * Checks that the IDs and the version match before applying changes, to prevent stale updates.
     */
    void apply(UnderwritingExecution execution) {
        if (!id().equals(execution.underwritingExecutionId())) {
            throw new IllegalArgumentException("Execution ID cannot change");
        }
        if (version() != execution.version()) {
            throw new IllegalArgumentException("Execution version is stale");
        }
        if (!loanApplicationId.equals(execution.loanApplicationId())
                || !correlationId.equals(execution.correlationId())) {
            throw new IllegalArgumentException("Execution identity cannot change");
        }
        applyValues(execution);
    }

    UnderwritingExecution toDomain() {
        return new UnderwritingExecution(
                id(),
                loanApplicationId,
                executionStatus,
                currentStep,
                correlationId,
                leaseOwner,
                leaseUntil,
                attemptCount,
                lastOutcomeCategory,
                lastErrorCode,
                version(),
                createdAt(),
                updatedAt());
    }

    private void applyValues(UnderwritingExecution execution) {
        loanApplicationId = execution.loanApplicationId();
        executionStatus = execution.executionStatus();
        currentStep = execution.currentStep();
        correlationId = execution.correlationId();
        leaseOwner = execution.leaseOwner();
        leaseUntil = execution.leaseUntil();
        attemptCount = execution.attemptCount();
        lastOutcomeCategory = execution.lastOutcomeCategory();
        lastErrorCode = execution.lastErrorCode();
        touch(execution.updatedAt());
    }
}