package com.digitalbank.lending.saga.disbursement.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the state, contract, and amount rules for disbursement confirmation.
 *
 * <p>The tests use canonical application data and run without Spring, database,
 * network, audit, or mock dependencies.</p>
 */
class DisbursementConfirmationGuardTest {

    private static final long CANONICAL_AMOUNT = 50_000_000L;
    private static final Instant EVENT_TIME = Instant.parse("2026-10-23T03:00:00Z");

    /** The decision vocabulary must stay explicit for future orchestration mapping. */
    @Test
    void decision_ShouldExposeOnlySupportedResults_WhenValuesAreListed() {
        assertThat(DisbursementConfirmationDecision.values())
                .containsExactly(
                        DisbursementConfirmationDecision.ALLOWED,
                        DisbursementConfirmationDecision.APPLICATION_NOT_APPROVED,
                        DisbursementConfirmationDecision.CONTRACT_NOT_SIGNED,
                        DisbursementConfirmationDecision.APPROVED_AMOUNT_MISMATCH);
    }

    /** Null canonical data is a caller programming error, not a business decision. */
    @Test
    void evaluate_ShouldRejectInput_WhenApplicationIsNull() {
        assertThatThrownBy(() -> DisbursementConfirmationGuard.evaluate(
                null,
                CANONICAL_AMOUNT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("application must not be null");
    }

    /** Matching amounts at the product boundaries and a representative value are allowed. */
    @ParameterizedTest(name = "approved amount {0}")
    @ValueSource(longs = {10_000_000L, CANONICAL_AMOUNT, 100_000_000L})
    void evaluate_ShouldAllowWithoutChangingInput_WhenApprovedSignedAmountMatches(
            long approvedAmount) {
        LoanApplicationData application = application(
                LoanApplicationStatus.APPROVED,
                approvedAmount,
                true);
        LoanApplicationData original = application(
                LoanApplicationStatus.APPROVED,
                approvedAmount,
                true);

        DisbursementConfirmationDecision decision =
                DisbursementConfirmationGuard.evaluate(application, approvedAmount);

        assertThat(decision).isEqualTo(DisbursementConfirmationDecision.ALLOWED);
        assertThat(application).isEqualTo(original);
    }

    /** Every non-approved canonical state must stop before contract and amount checks. */
    @ParameterizedTest(name = "status {0}")
    @EnumSource(
            value = LoanApplicationStatus.class,
            mode = EnumSource.Mode.EXCLUDE,
            names = "APPROVED")
    void evaluate_ShouldRejectStateFirst_WhenApplicationIsNotApproved(
            LoanApplicationStatus status) {
        LoanApplicationData application = application(
                status,
                approvedAmountFor(status),
                false);

        DisbursementConfirmationDecision decision =
                DisbursementConfirmationGuard.evaluate(
                        application,
                        CANONICAL_AMOUNT - 1);

        assertThat(decision)
                .isEqualTo(
                        DisbursementConfirmationDecision.APPLICATION_NOT_APPROVED);
    }

    /** Contract rejection must win even when the presented amount also differs. */
    @ParameterizedTest(name = "presented amount {0}")
    @ValueSource(longs = {CANONICAL_AMOUNT, CANONICAL_AMOUNT - 1})
    void evaluate_ShouldRejectContractBeforeAmount_WhenApprovedApplicationIsUnsigned(
            long presentedApprovedAmount) {
        LoanApplicationData application = application(
                LoanApplicationStatus.APPROVED,
                CANONICAL_AMOUNT,
                false);

        DisbursementConfirmationDecision decision =
                DisbursementConfirmationGuard.evaluate(
                        application,
                        presentedApprovedAmount);

        assertThat(decision)
                .isEqualTo(DisbursementConfirmationDecision.CONTRACT_NOT_SIGNED);
    }

    /** Any presented amount different from the canonical amount must be rejected. */
    @ParameterizedTest(name = "presented amount {0}")
    @ValueSource(longs = {
            CANONICAL_AMOUNT - 1,
            CANONICAL_AMOUNT + 1,
            10_000_000L,
            100_000_000L
    })
    void evaluate_ShouldRejectAmount_WhenApprovedSignedAmountDoesNotMatch(
            long presentedApprovedAmount) {
        LoanApplicationData application = application(
                LoanApplicationStatus.APPROVED,
                CANONICAL_AMOUNT,
                true);

        DisbursementConfirmationDecision decision =
                DisbursementConfirmationGuard.evaluate(
                        application,
                        presentedApprovedAmount);

        assertThat(decision)
                .isEqualTo(
                        DisbursementConfirmationDecision.APPROVED_AMOUNT_MISMATCH);
    }

    private static LoanApplicationData application(
            LoanApplicationStatus status,
            Long approvedAmount,
            boolean contractSigned) {
        return new LoanApplicationData(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                CANONICAL_AMOUNT,
                approvedAmount,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                contractSigned,
                contractSigned ? "1.0" : null,
                contractSigned ? EVENT_TIME : null,
                EVENT_TIME,
                0,
                EVENT_TIME,
                EVENT_TIME,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-1",
                        LoanDocumentType.INCOME_PROOF,
                        EVENT_TIME)));
    }

    private static Long approvedAmountFor(LoanApplicationStatus status) {
        return switch (status) {
            case PENDING_EVALUATION, MANUAL_REVIEW, REJECTED -> null;
            case APPROVED, DISBURSING, DISBURSED, DISBURSEMENT_FAILED ->
                    CANONICAL_AMOUNT;
        };
    }
}
