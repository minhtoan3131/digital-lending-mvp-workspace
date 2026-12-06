package com.digitalbank.lending.saga.disbursement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the rules of a disbursement transaction. They match the database checks.
 */
class DisbursementTransactionTest {

    private static final UUID TRANSACTION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID APPLICATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant LEASE_UNTIL = NOW.plusSeconds(15);
    private static final String FEE_TRANSACTION_REF = "FEE-TX-1";
    private static final UUID CORE_TRACE_NO =
            UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final String CORE_REFERENCE_NO = "CORE-7d0f3b0a2c9e4f51";

    @Test
    void initial_ShouldStartInInitWithVersionZero_WhenValuesAreValid() {
        DisbursementTransaction transaction = DisbursementTransaction.initial(
                TRANSACTION_ID, APPLICATION_ID, FEE_OPERATION_ID, CORRELATION_ID, NOW);

        assertThat(transaction.executionStatus()).isEqualTo(DisbursementExecutionStatus.INIT);
        assertThat(transaction.version()).isZero();
        assertThat(transaction.createdAt()).isEqualTo(NOW);
        assertThat(transaction.updatedAt()).isEqualTo(NOW);
        assertThat(transaction.leaseOwner()).isNull();
        assertThat(transaction.leaseUntil()).isNull();
        assertThat(transaction.attemptCount()).isZero();
        assertThat(transaction.feeTransactionRef()).isNull();
        assertThat(transaction.coreTraceNo()).isNull();
        assertThat(transaction.coreReferenceNo()).isNull();
        assertThat(transaction.failureReason()).isNull();
    }

    @Test
    void initial_ShouldRejectValue_WhenFeeOperationIdIsNotUuidV4() {
        UUID notV4 = UUID.fromString("33333333-3333-1333-8333-333333333333");

        assertThatThrownBy(() -> DisbursementTransaction.initial(
                TRANSACTION_ID, APPLICATION_ID, notV4, CORRELATION_ID, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeOperationId must be a UUID v4");
    }

    @Test
    void constructor_ShouldRejectValue_WhenUpdatedAtIsBeforeCreatedAt() {
        assertThatThrownBy(() -> new DisbursementTransaction(
                TRANSACTION_ID,
                APPLICATION_ID,
                DisbursementExecutionStatus.INIT,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                null,
                null,
                0,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                NOW,
                NOW.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("updatedAt must not be before createdAt");
    }

    @Test
    void constructor_ShouldAcceptLease_WhenInitHasOwnerAndEndTime() {
        DisbursementTransaction transaction = transaction(
                DisbursementExecutionStatus.INIT, "worker-a", LEASE_UNTIL, 1, null, null);

        assertThat(transaction.leaseOwner()).isEqualTo("worker-a");
        assertThat(transaction.leaseUntil()).isEqualTo(LEASE_UNTIL);
    }

    @Test
    void constructor_ShouldRejectValue_WhenOnlyLeaseOwnerIsSet() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT, "worker-a", null, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("leaseOwner and leaseUntil must be set together");
    }

    @Test
    void constructor_ShouldRejectValue_WhenOnlyLeaseUntilIsSet() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT, null, LEASE_UNTIL, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("leaseOwner and leaseUntil must be set together");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void constructor_ShouldRejectValue_WhenLeaseOwnerIsBlank(String leaseOwner) {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT, leaseOwner, LEASE_UNTIL, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("leaseOwner must not be blank and must have at most 128 characters");
    }

    @Test
    void constructor_ShouldRejectValue_WhenLeaseOwnerIsTooLong() {
        String tooLong = "a".repeat(129);

        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT, tooLong, LEASE_UNTIL, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("leaseOwner must not be blank and must have at most 128 characters");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {"FAILED", "COMPLETED"})
    void constructor_ShouldRejectValue_WhenFinishedTransactionHoldsLease(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transactionWithValidResult(status, "worker-a", LEASE_UNTIL))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A finished transaction must not hold a lease");
    }

    @Test
    void constructor_ShouldRejectValue_WhenAttemptCountIsNegative() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT, null, null, -1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("attemptCount must not be negative");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "FEE_COLLECTED", "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN", "COMPLETED"})
    void constructor_ShouldRejectValue_WhenFeeIsCollectedButReferenceIsMissing(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transaction(status, null, null, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeTransactionRef is required after the fee is collected");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void constructor_ShouldRejectValue_WhenFeeTransactionRefIsBlank(String feeTransactionRef) {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.FEE_COLLECTED, null, null, 1, feeTransactionRef, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeTransactionRef must not be blank and must have at most 64 characters");
    }

    @Test
    void constructor_ShouldRejectValue_WhenFeeTransactionRefIsTooLong() {
        String tooLong = "r".repeat(65);

        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.FEE_COLLECTED, null, null, 1, tooLong, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeTransactionRef must not be blank and must have at most 64 characters");
    }

    @Test
    void constructor_ShouldAcceptFailedTransaction_WhenFailureReasonIsSet() {
        DisbursementTransaction transaction = transactionWithValidResult(
                DisbursementExecutionStatus.FAILED, null, null);

        assertThat(transaction.failureReason())
                .isEqualTo(DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE);
    }

    @Test
    void constructor_ShouldRejectValue_WhenFailedTransactionHasNoFailureReason() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.FAILED, null, null, 1, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("failureReason must be set if and only if the status is FAILED");
    }

    @Test
    void constructor_ShouldRejectValue_WhenFailureReasonIsSetOnInit() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.INIT,
                null,
                null,
                1,
                null,
                DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("failureReason must be set if and only if the status is FAILED");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void constructor_ShouldAcceptTraceNoWithoutReferenceNo_WhenCoreResultIsNotKnown(
            DisbursementExecutionStatus status) {
        DisbursementTransaction transaction =
                transactionWithValidResult(status, "worker-a", LEASE_UNTIL);

        assertThat(transaction.coreTraceNo()).isEqualTo(CORE_TRACE_NO);
        assertThat(transaction.coreReferenceNo()).isNull();
    }

    @Test
    void constructor_ShouldAcceptCoreFields_WhenTransactionIsCompleted() {
        DisbursementTransaction transaction = transactionWithValidResult(
                DisbursementExecutionStatus.COMPLETED, null, null);

        assertThat(transaction.coreTraceNo()).isEqualTo(CORE_TRACE_NO);
        assertThat(transaction.coreReferenceNo()).isEqualTo(CORE_REFERENCE_NO);
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN", "COMPLETED"})
    void constructor_ShouldRejectValue_WhenCoreTraceNoIsMissingAfterCoreTransferStarts(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transaction(
                status, null, null, 1, FEE_TRANSACTION_REF, null, coreReferenceNoFor(status), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreTraceNo must be set if and only if the core transfer has started");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "INIT", "FEE_COLLECTED", "FAILED"})
    void constructor_ShouldRejectValue_WhenCoreTraceNoIsSetBeforeCoreTransferStarts(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transaction(
                status, null, null, 1, feeRefFor(status), CORE_TRACE_NO, null,
                failureReasonFor(status)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreTraceNo must be set if and only if the core transfer has started");
    }

    @Test
    void constructor_ShouldRejectValue_WhenCoreTraceNoIsNotUuidV4() {
        UUID notV4 = UUID.fromString("55555555-5555-1555-8555-555555555555");

        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.CORE_DISBURSING,
                "worker-a", LEASE_UNTIL, 1, FEE_TRANSACTION_REF, notV4, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreTraceNo must be a UUID v4");
    }

    @Test
    void constructor_ShouldRejectValue_WhenCompletedTransactionHasNoCoreReferenceNo() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.COMPLETED,
                null, null, 1, FEE_TRANSACTION_REF, CORE_TRACE_NO, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreReferenceNo must be set if and only if the status is COMPLETED");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class, names = {
            "CORE_DISBURSING", "CORE_TIMEOUT_UNKNOWN"})
    void constructor_ShouldRejectValue_WhenCoreReferenceNoIsSetBeforeCompleted(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transaction(
                status, "worker-a", LEASE_UNTIL, 1, FEE_TRANSACTION_REF, CORE_TRACE_NO,
                CORE_REFERENCE_NO, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreReferenceNo must be set if and only if the status is COMPLETED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void constructor_ShouldRejectValue_WhenCoreReferenceNoIsBlank(String coreReferenceNo) {
        assertThatThrownBy(() -> completedWithCoreReferenceNo(coreReferenceNo))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreReferenceNo must not be blank and must have at most 64 characters");
    }

    @Test
    void constructor_ShouldRejectValue_WhenCoreReferenceNoIsTooLong() {
        assertThatThrownBy(() -> completedWithCoreReferenceNo("c".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("coreReferenceNo must not be blank and must have at most 64 characters");
    }

    @Test
    void constructor_ShouldRejectValue_WhenUnknownTransactionHasNoNextAttempt() {
        assertThatThrownBy(() -> transaction(
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN,
                null, null, 1, null, FEE_TRANSACTION_REF, CORE_TRACE_NO, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "nextAttemptAt must be set if and only if the status is "
                                + "CORE_TIMEOUT_UNKNOWN");
    }

    @ParameterizedTest
    @EnumSource(value = DisbursementExecutionStatus.class,
            names = "CORE_TIMEOUT_UNKNOWN", mode = EnumSource.Mode.EXCLUDE)
    void constructor_ShouldRejectValue_WhenOtherStatusHasNextAttempt(
            DisbursementExecutionStatus status) {
        assertThatThrownBy(() -> transaction(
                status, null, null, 1, NOW, feeRefFor(status), coreTraceNoFor(status),
                coreReferenceNoFor(status), failureReasonFor(status)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "nextAttemptAt must be set if and only if the status is "
                                + "CORE_TIMEOUT_UNKNOWN");
    }

    @Test
    void constructor_ShouldKeepOriginalIdentifiers_WhenRefundIsPendingOrFinished() {
        UUID refundId = UUID.randomUUID();
        DisbursementTransaction pending = refundTicket(
                DisbursementExecutionStatus.FEE_REFUNDING, FEE_TRANSACTION_REF, CORE_TRACE_NO,
                "ACCOUNT_CLOSED", refundId, null, null);
        DisbursementTransaction finished = refundTicket(
                DisbursementExecutionStatus.FAILED, FEE_TRANSACTION_REF, CORE_TRACE_NO,
                "ACCOUNT_CLOSED", refundId, "REFUND-1",
                DisbursementFailureReason.CORE_REJECTED_FEE_REFUNDED);

        assertThat(pending.feeRefundRef()).isNull();
        assertThat(finished.refundOperationId()).isEqualTo(pending.refundOperationId());
        assertThat(finished.coreTraceNo()).isEqualTo(pending.coreTraceNo());
        assertThat(finished.feeTransactionRef()).isEqualTo(pending.feeTransactionRef());
        assertThat(finished.feeRefundRef()).isEqualTo("REFUND-1");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void constructor_ShouldRequireOriginalFeeAndCoreTrace_WhenCoreHasRejected(boolean finished) {
        var status = finished ? DisbursementExecutionStatus.FAILED
                : DisbursementExecutionStatus.FEE_REFUNDING;
        var reason = finished ? DisbursementFailureReason.CORE_REJECTED_FEE_REFUNDED : null;
        var refundRef = finished ? "REFUND-1" : null;
        UUID refundId = UUID.randomUUID();
        assertThatThrownBy(() -> refundTicket(
                status, null, CORE_TRACE_NO, "ACCOUNT_CLOSED", refundId, refundRef, reason))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("feeTransactionRef");
        assertThatThrownBy(() -> refundTicket(
                status, FEE_TRANSACTION_REF, null, "ACCOUNT_CLOSED", refundId, refundRef, reason))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("coreTraceNo");
    }

    @Test
    void constructor_ShouldRejectInvalidRefundFields() {
        var pending = DisbursementExecutionStatus.FEE_REFUNDING;
        UUID refundId = UUID.randomUUID();

        for (String code : new String[] {null, " ", "C".repeat(33)}) {
            assertThatThrownBy(() -> refundTicket(
                    pending, FEE_TRANSACTION_REF, CORE_TRACE_NO, code, refundId, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("coreRejectionCode");
        }
        for (UUID id : new UUID[] {null, new UUID(0, 0)}) {
            assertThatThrownBy(() -> refundTicket(
                    pending, FEE_TRANSACTION_REF, CORE_TRACE_NO, "ACCOUNT_CLOSED", id, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("refundOperationId");
        }
        for (String ref : new String[] {null, " ", "R".repeat(65)}) {
            assertThatThrownBy(() -> refundTicket(
                    DisbursementExecutionStatus.FAILED, FEE_TRANSACTION_REF, CORE_TRACE_NO,
                    "ACCOUNT_CLOSED", refundId, ref,
                    DisbursementFailureReason.CORE_REJECTED_FEE_REFUNDED))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("feeRefundRef");
        }
        assertThatThrownBy(() -> refundTicket(
                pending, FEE_TRANSACTION_REF, CORE_TRACE_NO, "ACCOUNT_CLOSED", refundId,
                "REFUND-1", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("feeRefundRef");
    }

    @Test
    void constructor_ShouldRejectRefundFields_WhenCoreDidNotReject() {
        var status = DisbursementExecutionStatus.INIT;
        UUID refundId = UUID.randomUUID();
        assertThatThrownBy(() -> refundTicket(
                status, null, null, "ACCOUNT_CLOSED", null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("coreRejectionCode");
        assertThatThrownBy(() -> refundTicket(status, null, null, null, refundId, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("refundOperationId");
        assertThatThrownBy(() -> refundTicket(status, null, null, null, null, "REFUND-1", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("feeRefundRef");
    }

    @ParameterizedTest
    @EnumSource(OperatorReviewReason.class)
    void constructor_ShouldAcceptOperatorReview_WhenReasonMatchesStatus(
            OperatorReviewReason reason) {
        DisbursementTransaction ticket = withOperatorReview(
                transactionWithValidResult(reason.waitingStatus(), null, null), reason, NOW);

        assertThat(ticket.waitsForOperator()).isTrue();
        assertThat(ticket.executionStatus()).isEqualTo(reason.waitingStatus());
    }

    @Test
    void constructor_ShouldNotWaitForOperator_WhenNoReasonIsSet() {
        DisbursementTransaction ticket = transactionWithValidResult(
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, null, null);

        assertThat(ticket.waitsForOperator()).isFalse();
    }

    @Test
    void constructor_ShouldRejectOperatorReview_WhenOnlyOneFieldIsSet() {
        DisbursementTransaction unknown = transactionWithValidResult(
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, null, null);

        assertThatThrownBy(() -> withOperatorReview(
                unknown, OperatorReviewReason.CORE_OUTCOME_UNRESOLVED, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("operatorReviewReason and operatorReviewAt must be set together");
        assertThatThrownBy(() -> withOperatorReview(unknown, null, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("operatorReviewReason and operatorReviewAt must be set together");
    }

    /**
     * A reason is valid only in the status where it can happen, so the status keeps showing the
     * step where automatic work stopped.
     */
    @ParameterizedTest
    @EnumSource(DisbursementExecutionStatus.class)
    void constructor_ShouldRejectOperatorReview_WhenReasonDoesNotMatchStatus(
            DisbursementExecutionStatus status) {
        DisbursementTransaction ticket = transactionWithValidResult(status, null, null);

        for (OperatorReviewReason reason : OperatorReviewReason.values()) {
            if (reason.waitingStatus() == status) {
                continue;
            }
            assertThatThrownBy(() -> withOperatorReview(ticket, reason, NOW))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("needs status " + reason.waitingStatus());
        }
    }

    @Test
    void constructor_ShouldRejectOperatorReview_WhenTransactionHoldsLease() {
        DisbursementTransaction claimed = transactionWithValidResult(
                DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN, "worker-a", LEASE_UNTIL);

        assertThatThrownBy(() -> withOperatorReview(
                claimed, OperatorReviewReason.CORE_OUTCOME_UNRESOLVED, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A transaction that waits for an operator must not hold a lease");
    }

    @Test
    void constructor_ShouldRejectOperatorReview_WhenReviewTimeIsBeforeCreation() {
        DisbursementTransaction refunding = transactionWithValidResult(
                DisbursementExecutionStatus.FEE_REFUNDING, null, null);

        assertThatThrownBy(() -> withOperatorReview(
                refunding, OperatorReviewReason.FEE_REFUND_UNCONFIRMED, NOW.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("operatorReviewAt must not be before createdAt");
    }

    private static DisbursementTransaction withOperatorReview(
            DisbursementTransaction ticket, OperatorReviewReason reason, Instant reviewAt) {
        return new DisbursementTransaction(
                ticket.disbursementTransactionId(), ticket.loanApplicationId(),
                ticket.executionStatus(), ticket.feeOperationId(), ticket.correlationId(),
                ticket.leaseOwner(), ticket.leaseUntil(), ticket.attemptCount(),
                ticket.nextAttemptAt(), ticket.feeTransactionRef(), ticket.coreTraceNo(),
                ticket.coreReferenceNo(), ticket.coreRejectionCode(), ticket.refundOperationId(),
                ticket.feeRefundRef(), ticket.failureReason(), reason, reviewAt, ticket.version(),
                ticket.createdAt(), ticket.updatedAt());
    }

    private static DisbursementTransaction refundTicket(
            DisbursementExecutionStatus status, String feeRef, UUID coreTrace, String rejectionCode,
            UUID refundId, String refundRef, DisbursementFailureReason failureReason) {
        return new DisbursementTransaction(
                TRANSACTION_ID, APPLICATION_ID, status, FEE_OPERATION_ID, CORRELATION_ID,
                null, null, 1, null, feeRef, coreTrace, null, rejectionCode, refundId, refundRef,
                failureReason, null, null, 0, NOW, NOW);
    }

    private static DisbursementTransaction transaction(
            DisbursementExecutionStatus status,
            String leaseOwner,
            Instant leaseUntil,
            int attemptCount,
            String feeTransactionRef,
            DisbursementFailureReason failureReason) {
        return transaction(
                status, leaseOwner, leaseUntil, attemptCount, feeTransactionRef, null, null,
                failureReason);
    }

    private static DisbursementTransaction transaction(
            DisbursementExecutionStatus status,
            String leaseOwner,
            Instant leaseUntil,
            int attemptCount,
            String feeTransactionRef,
            UUID coreTraceNo,
            String coreReferenceNo,
            DisbursementFailureReason failureReason) {
        return transaction(
                status, leaseOwner, leaseUntil, attemptCount, nextAttemptAtFor(status),
                feeTransactionRef, coreTraceNo, coreReferenceNo, failureReason);
    }

    private static DisbursementTransaction transaction(
            DisbursementExecutionStatus status,
            String leaseOwner,
            Instant leaseUntil,
            int attemptCount,
            Instant nextAttemptAt,
            String feeTransactionRef,
            UUID coreTraceNo,
            String coreReferenceNo,
            DisbursementFailureReason failureReason) {
        return new DisbursementTransaction(
                TRANSACTION_ID,
                APPLICATION_ID,
                status,
                FEE_OPERATION_ID,
                CORRELATION_ID,
                leaseOwner,
                leaseUntil,
                attemptCount,
                nextAttemptAt,
                feeTransactionRef,
                coreTraceNo,
                coreReferenceNo,
                status == DisbursementExecutionStatus.FEE_REFUNDING ? "ACCOUNT_CLOSED" : null,
                status == DisbursementExecutionStatus.FEE_REFUNDING ? UUID.randomUUID() : null,
                null,
                failureReason,
                null,
                null,
                0,
                NOW,
                NOW);
    }

    private static Instant nextAttemptAtFor(DisbursementExecutionStatus status) {
        return status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN ? NOW : null;
    }

    private static DisbursementTransaction completedWithCoreReferenceNo(String coreReferenceNo) {
        return transaction(
                DisbursementExecutionStatus.COMPLETED,
                null, null, 1, FEE_TRANSACTION_REF, CORE_TRACE_NO, coreReferenceNo, null);
    }

    // Valid for every status, so a test breaks only one rule.
    private static DisbursementTransaction transactionWithValidResult(
            DisbursementExecutionStatus status,
            String leaseOwner,
            Instant leaseUntil) {
        return transaction(
                status,
                leaseOwner,
                leaseUntil,
                1,
                feeRefFor(status),
                coreTraceNoFor(status),
                coreReferenceNoFor(status),
                failureReasonFor(status));
    }

    private static String feeRefFor(DisbursementExecutionStatus status) {
        boolean hasFeeResult = status != DisbursementExecutionStatus.INIT
                && status != DisbursementExecutionStatus.FAILED;
        return hasFeeResult ? FEE_TRANSACTION_REF : null;
    }

    private static UUID coreTraceNoFor(DisbursementExecutionStatus status) {
        boolean coreStarted = status == DisbursementExecutionStatus.CORE_DISBURSING
                || status == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN
                || status == DisbursementExecutionStatus.FEE_REFUNDING
                || status == DisbursementExecutionStatus.COMPLETED;
        return coreStarted ? CORE_TRACE_NO : null;
    }

    private static String coreReferenceNoFor(DisbursementExecutionStatus status) {
        return status == DisbursementExecutionStatus.COMPLETED ? CORE_REFERENCE_NO : null;
    }

    private static DisbursementFailureReason failureReasonFor(
            DisbursementExecutionStatus status) {
        return status == DisbursementExecutionStatus.FAILED
                ? DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE
                : null;
    }
}
