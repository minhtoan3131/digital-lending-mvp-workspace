package com.digitalbank.lending.saga.underwriting.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The technical lifecycle of the underwriting process, as a state machine:
 * {@code READY}, {@code PROCESSING}, {@code COMPLETED} and {@code OPERATIONAL_FAILED}. It is
 * separate from the loan application status.
 *
 * <p>It is an immutable record. A state change creates a new instance. All rules are checked
 * here: the worker only sends an intent, and this class decides if it is valid and what the next
 * state is.</p>
 *
 * <p>A lease controls who owns the processing. {@code version} gives optimistic locking. An
 * attempt limit stops crash loops.</p>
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
     * Starts in READY at the first step (AML) with 0 attempts.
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
     * Moves to PROCESSING and sets the lease. If the attempt limit is reached, it returns an
     * OPERATIONAL_FAILED result.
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
     * Saves a finished step, moves to the next step, sets READY and releases the lease.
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
     * Sets COMPLETED after all steps and releases the lease.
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
     * Sets OPERATIONAL_FAILED for a technical error, stops processing and releases the lease.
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
     * Used when the attempt limit is exceeded during a claim.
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
     * Checks that the worker still owns an active claim. A lease is not active at its exact expiry
     * time, so a worker cannot commit a provider result after losing ownership.
     *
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

    private void requireCurrentTime(Instant value) {
        requireNonNull(value, "transitionTime");
        if (value.isBefore(updatedAt)) {
            throw new IllegalArgumentException("transitionTime must not be before updatedAt");
        }
    }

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

    private static String requireSafeCategory(String value) {
        validateSafeValue(value, SAFE_CATEGORY, "outcomeCategory");
        if (value == null) {
            throw new IllegalArgumentException("outcomeCategory must not be null");
        }
        return value;
    }

    private static String requireSafeErrorCode(String value) {
        validateSafeValue(value, SAFE_ERROR_CODE, "errorCode");
        if (value == null) {
            throw new IllegalArgumentException("errorCode must not be null");
        }
        return value;
    }

    private static void validateSafeValue(String value, String pattern, String field) {
        if (value != null && !value.matches(pattern)) {
            throw new IllegalArgumentException(field + " has an invalid safe format");
        }
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || !value.equals(value.strip())) {
            throw new IllegalArgumentException(field + " must be non-blank and trimmed");
        }
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(field + " is too long");
        }
        return value;
    }

    private static void requireUuid(UUID value, String field) {
        requireNonNull(value, field);
        if (value.version() != 4) {
            throw new IllegalArgumentException(field + " must be a UUID v4");
        }
    }

    private static void requirePositive(Duration value, String field) {
        requireNonNull(value, field);
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(field + " must be positive");
        }
    }

    private static <T> T requireNonNull(T value, String field) {
        if (value == null) {
            throw new IllegalArgumentException(field + " must not be null");
        }
        return value;
    }
}