package com.digitalbank.lending.saga.underwriting.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Domain Entity that manages the technical lifecycle of the loan underwriting process.
 *
 * <p>The entity works as a state machine with the states
 * {@code READY}, {@code PROCESSING}, {@code COMPLETED}, and
 * {@code OPERATIONAL_FAILED}, separate from the business status of the loan application.</p>
 *
 * <p>It is implemented as an immutable {@link Record}. State changes do not modify
 * the current instance but create a new instance. All invariants are checked
 * inside the domain model.</p>
 *
 * <p>The worker only sends a command/intent to the entity. The
 * {@code UnderwritingExecution} is responsible for checking whether the command
 * is valid and deciding the next state.</p>
 *
 * <p>The process uses a lease to control processing ownership, optimistic locking
 * through {@code version}, and an attempt limit to prevent crash loops.</p>
 *
 * @param underwritingExecutionId Unique ID of the execution.
 * @param loanApplicationId       ID of the related loan application.
 * @param executionStatus         Technical status of the execution.
 * @param currentStep             Current step in the underwriting pipeline.
 * @param correlationId           ID used to trace the execution flow.
 * @param leaseOwner              Worker that owns the lease, if any.
 * @param leaseUntil              Time when the lease expires, if any.
 * @param attemptCount            number of consecutive claims for the current step;
 *                                reset after a successful checkpoint
 * @param lastOutcomeCategory     Last outcome category.
 * @param lastErrorCode           Last technical error code.
 * @param version                 Version used for optimistic locking.
 * @param createdAt               Time when the record was created (UTC).
 * @param updatedAt               Time when the record was last updated (UTC).
 */

public record UnderwritingExecution(
        UUID underwritingExecutionId,
        UUID loanApplicationId,
        UnderwritingExecutionStatus executionStatus,
        UnderwritingStep currentStep,
        UUID correlationId,
        String leaseOwner,
        Instant leaseUntil,
        int attemptCount,
        String lastOutcomeCategory,
        String lastErrorCode,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    private static final String SAFE_CATEGORY = "^[A-Z][A-Z0-9_]{0,31}$";
    private static final String SAFE_ERROR_CODE = "^[A-Z][A-Z0-9_]{0,63}$";

    /**
     * Compact constructor for UnderwritingExecution.
     * Validates that all required fields are present, IDs are valid UUID v4,
     * numbers are non-negative, and the state rules are correctly maintained.
     */
    public UnderwritingExecution {
        requireUuid(underwritingExecutionId, "underwritingExecutionId");
        requireUuid(loanApplicationId, "loanApplicationId");
        requireUuid(correlationId, "correlationId");
        requireNonNull(executionStatus, "executionStatus");
        requireNonNull(currentStep, "currentStep");
        requireNonNull(createdAt, "createdAt");
        requireNonNull(updatedAt, "updatedAt");

        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
        if (attemptCount < 0) {
            throw new IllegalArgumentException("attemptCount must not be negative");
        }
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }

        validateSafeValue(lastOutcomeCategory, SAFE_CATEGORY, "lastOutcomeCategory");
        validateSafeValue(lastErrorCode, SAFE_ERROR_CODE, "lastErrorCode");
        validateState(
                executionStatus,
                currentStep,
                leaseOwner,
                leaseUntil,
                lastOutcomeCategory,
                lastErrorCode);
    }

    /**
     * Creates a new, initial underwriting execution for a loan application.
     * The process starts in READY status at the first step (AML) with 0 attempts.
     *
     * @param underwritingExecutionId Unique ID for this execution record.
     * @param loanApplicationId       Unique ID of the associated loan application.
     * @param correlationId           Traceability ID for tracking requests across services.
     * @param now                     Current timestamp when this record is created.
     * @return A new UnderwritingExecution in READY status.
     */
    public static UnderwritingExecution initial(
            UUID underwritingExecutionId,
            UUID loanApplicationId,
            UUID correlationId,
            Instant now) {
        return new UnderwritingExecution(
                underwritingExecutionId,
                loanApplicationId,
                UnderwritingExecutionStatus.READY,
                UnderwritingStep.AML,
                correlationId,
                null,
                null,
                0,
                null,
                null,
                0,
                now,
                now);
    }

    /**
     * Claims this execution for a worker node to process.
     * Changes status to PROCESSING and sets the worker lease time.
     * If attemptCount reaches maxAttempts, it returns an operational failure.
     *
     * @param newLeaseOwner Name or ID of the worker claiming the job.
     * @param claimedAt     Timestamp when the worker claims the job.
     * @param leaseDuration How long the worker holds the job lock.
     * @param maxAttempts maximum consecutive claims allowed for the current step
     * @return Updated execution in PROCESSING or OPERATIONAL_FAILED status.
     */
    public UnderwritingExecution claim(
            String newLeaseOwner,
            Instant claimedAt,
            Duration leaseDuration,
            int maxAttempts) {
        String owner = requireText(newLeaseOwner, "newLeaseOwner", 128);
        requireNonNull(claimedAt, "claimedAt");
        requirePositive(leaseDuration, "leaseDuration");
        requireCurrentTime(claimedAt);
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("maxAttempts must be positive");
        }

        boolean ready = executionStatus == UnderwritingExecutionStatus.READY;
        boolean expired = executionStatus == UnderwritingExecutionStatus.PROCESSING
                && !leaseUntil.isAfter(claimedAt);
        if (!ready && !expired) {
            throw new IllegalStateException("Underwriting execution is not claimable");
        }

        if (attemptCount >= maxAttempts) {
            return operationalFailureWithoutClaim(
                    "OPERATIONAL_FAILURE",
                    "UNDERWRITING_ATTEMPT_LIMIT_EXCEEDED",
                    claimedAt);
        }

        return copy(
                UnderwritingExecutionStatus.PROCESSING,
                currentStep,
                owner,
                claimedAt.plus(leaseDuration),
                attemptCount + 1,
                lastOutcomeCategory,
                null,
                claimedAt);
    }

    /**
     * Saves progress after successfully completing a step and moves to the next step.
     * Resets status back to READY and releases the worker lease.
     *
     * @param expectedVersion    Expected record version for optimistic locking.
     * @param expectedStep       Step expected to be completed.
     * @param expectedLeaseOwner Worker ID that should currently hold the lease.
     * @param outcomeCategory    Outcome category for the completed step.
     * @param checkpointedAt     Timestamp of the checkpoint.
     * @return Updated execution in READY status for the next step.
     */
    public UnderwritingExecution checkpoint(
            long expectedVersion,
            UnderwritingStep expectedStep,
            String expectedLeaseOwner,
            String outcomeCategory,
            Instant checkpointedAt) {
        requireCurrentTime(checkpointedAt);
        requireOwnedClaim(
                expectedVersion,
                expectedStep,
                expectedLeaseOwner,
                checkpointedAt);

        UnderwritingStep nextStep = switch (currentStep) {
            case AML -> UnderwritingStep.CIC;
            case CIC -> UnderwritingStep.EKYC;
            case EKYC -> UnderwritingStep.RULE;
            case RULE, COMPLETED -> throw new IllegalStateException(
                    "The current step cannot create another checkpoint");
        };

        return copy(
                UnderwritingExecutionStatus.READY,
                nextStep,
                null,
                null,
                0,
                requireSafeCategory(outcomeCategory),
                null,
                checkpointedAt);
    }

    /**
     * Marks the whole underwriting process as fully COMPLETED after finishing all steps.
     * Releases the worker lease.
     *
     * @param expectedVersion    Expected record version for optimistic locking.
     * @param expectedStep       Step expected to be completed.
     * @param expectedLeaseOwner Worker ID that should currently hold the lease.
     * @param outcomeCategory    Final outcome category of the process.
     * @param completedAt        Timestamp when the process completed.
     * @return Updated execution in COMPLETED status.
     */
    public UnderwritingExecution complete(
            long expectedVersion,
            UnderwritingStep expectedStep,
            String expectedLeaseOwner,
            String outcomeCategory,
            Instant completedAt) {
        requireCurrentTime(completedAt);
        requireOwnedClaim(
                expectedVersion,
                expectedStep,
                expectedLeaseOwner,
                completedAt);


        return copy(
                UnderwritingExecutionStatus.COMPLETED,
                UnderwritingStep.COMPLETED,
                null,
                null,
                attemptCount,
                requireSafeCategory(outcomeCategory),
                null,
                completedAt);
    }

    /**
     * Marks the execution as OPERATIONAL_FAILED when a system or technical error occurs.
     * Stops further processing and releases the worker lease.
     *
     * @param expectedVersion    Expected record version for optimistic locking.
     * @param expectedStep       Step where the error occurred.
     * @param expectedLeaseOwner Worker ID that should currently hold the lease.
     * @param outcomeCategory    Error outcome category.
     * @param errorCode          Safe error code describing the failure.
     * @param failedAt           Timestamp when the failure occurred.
     * @return Updated execution in OPERATIONAL_FAILED status.
     */
    public UnderwritingExecution failOperationally(
            long expectedVersion,
            UnderwritingStep expectedStep,
            String expectedLeaseOwner,
            String outcomeCategory,
            String errorCode,
            Instant failedAt) {
        requireCurrentTime(failedAt);
        requireOwnedClaim(
                expectedVersion,
                expectedStep,
                expectedLeaseOwner,
                failedAt);

        return copy(
                UnderwritingExecutionStatus.OPERATIONAL_FAILED,
                currentStep,
                null,
                null,
                attemptCount,
                requireSafeCategory(outcomeCategory),
                requireSafeErrorCode(errorCode),
                failedAt);
    }

    /**
     * Creates an operational failure state without checking lease ownership.
     * Used internally when the maximum attempt limit is exceeded during a claim.
     */
    private UnderwritingExecution operationalFailureWithoutClaim(
            String outcomeCategory,
            String errorCode,
            Instant failedAt) {
        return copy(
                UnderwritingExecutionStatus.OPERATIONAL_FAILED,
                currentStep,
                null,
                null,
                attemptCount,
                outcomeCategory,
                errorCode,
                failedAt);
    }

    /**
     * Verifies that the expected worker still owns an active claim.
     *
     * <p>A lease is no longer active at its exact expiration time. The
     * worker must not commit a provider result after losing ownership.</p>
     *
     * @param expectedVersion version read when the work was claimed
     * @param expectedStep step processed by the worker
     * @param expectedLeaseOwner worker that claimed the execution
     * @param transitionAt time when the state transition is committed
     * @throws StaleUnderwritingExecutionException when any guard no longer matches
     */
    private void requireOwnedClaim(
            long expectedVersion,
            UnderwritingStep expectedStep,
            String expectedLeaseOwner,
            Instant transitionAt) {
        boolean activeLease = leaseUntil != null && leaseUntil.isAfter(transitionAt);
        if (executionStatus != UnderwritingExecutionStatus.PROCESSING
                || version != expectedVersion
                || currentStep != expectedStep
                || !leaseOwner.equals(expectedLeaseOwner)
                || !activeLease) {
            throw new StaleUnderwritingExecutionException();
        }
    }

    /**
     * Creates a new instance of UnderwritingExecution with updated field values.
     */
    private UnderwritingExecution copy(
            UnderwritingExecutionStatus newStatus,
            UnderwritingStep newStep,
            String newLeaseOwner,
            Instant newLeaseUntil,
            int newAttemptCount,
            String newOutcomeCategory,
            String newErrorCode,
            Instant newUpdatedAt) {
        return new UnderwritingExecution(
                underwritingExecutionId,
                loanApplicationId,
                newStatus,
                newStep,
                correlationId,
                newLeaseOwner,
                newLeaseUntil,
                newAttemptCount,
                newOutcomeCategory,
                newErrorCode,
                version,
                createdAt,
                newUpdatedAt);
    }

    /**
     * Checks that the transition time is not null and not earlier than the last update time.
     */
    private void requireCurrentTime(Instant value) {
        requireNonNull(value, "transitionTime");
        if (value.isBefore(updatedAt)) {
            throw new IllegalArgumentException("transitionTime must not be before updatedAt");
        }
    }

    /**
     * Validates state consistency rules for lease ownership, COMPLETED, and OPERATIONAL_FAILED states.
     */
    private static void validateState(
            UnderwritingExecutionStatus status,
            UnderwritingStep step,
            String owner,
            Instant until,
            String outcomeCategory,
            String errorCode) {
        boolean processing = status == UnderwritingExecutionStatus.PROCESSING;
        if (processing != (owner != null && until != null)) {
            throw new IllegalArgumentException("Only PROCESSING may own a complete lease");
        }
        if (processing) {
            requireText(owner, "leaseOwner", 128);
        }

        boolean completed = status == UnderwritingExecutionStatus.COMPLETED;
        if (completed != (step == UnderwritingStep.COMPLETED)) {
            throw new IllegalArgumentException("COMPLETED status and step must match");
        }
        if (completed && outcomeCategory == null) {
            throw new IllegalArgumentException("Completed execution requires an outcome category");
        }

        boolean failed = status == UnderwritingExecutionStatus.OPERATIONAL_FAILED;
        if (failed != (errorCode != null)) {
            throw new IllegalArgumentException("Operational failure requires one safe error code");
        }
        if (failed && outcomeCategory == null) {
            throw new IllegalArgumentException("Operational failure requires an outcome category");
        }
    }

    /**
     * Ensures outcome category is not null and matches the safe format regex.
     */
    private static String requireSafeCategory(String value) {
        validateSafeValue(value, SAFE_CATEGORY, "outcomeCategory");
        if (value == null) {
            throw new IllegalArgumentException("outcomeCategory must not be null");
        }
        return value;
    }

    /**
     * Ensures error code is not null and matches the safe format regex.
     */
    private static String requireSafeErrorCode(String value) {
        validateSafeValue(value, SAFE_ERROR_CODE, "errorCode");
        if (value == null) {
            throw new IllegalArgumentException("errorCode must not be null");
        }
        return value;
    }

    /**
     * Validates that a string value matches a given regular expression pattern if not null.
     */
    private static void validateSafeValue(String value, String pattern, String field) {
        if (value != null && !value.matches(pattern)) {
            throw new IllegalArgumentException(field + " has an invalid safe format");
        }
    }

    /**
     * Checks that a string is non-null, non-blank, trimmed, and does not exceed maximum length.
     */
    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || !value.equals(value.strip())) {
            throw new IllegalArgumentException(field + " must be non-blank and trimmed");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(field + " is too long");
        }
        return value;
    }

    /**
     * Checks that a UUID value is non-null and has version 4.
     */
    private static void requireUuid(UUID value, String field) {
        requireNonNull(value, field);
        if (value.version() != 4) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
    }

    /**
     * Checks that a Duration value is non-null and strictly greater than zero.
     */
    private static void requirePositive(Duration value, String field) {
        requireNonNull(value, field);
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(field + " must be positive");
        }
    }

    /**
     * Checks that an object reference is not null.
     */
    private static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
        return value;
    }
}