package com.digitalbank.lending.saga.disbursement.internal;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;

/**
 * Evaluates canonical state before disbursement confirmation can continue.
 *
 * <p>This class is intentionally a pure policy. It reads one canonical loan
 * application and returns a typed decision. It does not load or change data,
 * open a transaction, write audit events, call providers, or create financial
 * state.</p>
 *
 * <p>Future confirmation orchestration must preserve this order:</p>
 * <ol>
 *   <li>enforce resource ownership;</li>
 *   <li>perform idempotency admission;</li>
 *   <li>evaluate this policy;</li>
 *   <li>record required audit for a rejected decision;</li>
 *   <li>create financial state only after {@code ALLOWED}.</li>
 * </ol>
 */
final class DisbursementConfirmationGuard {

    private DisbursementConfirmationGuard() {
    }

    /**
     * Evaluates state, signed contract, and exact approved amount in that order.
     *
     * <p>An {@code APPROVED} application always has a canonical approved amount
     * because {@link LoanApplicationData} protects that invariant.</p>
     *
     * @param application canonical application loaded from Saga-owned state
     * @param presentedApprovedAmount amount supplied for future confirmation
     * @return the first rejected decision, or {@code ALLOWED} when all rules pass
     * @throws IllegalArgumentException when the canonical application is null
     */
    static DisbursementConfirmationDecision evaluate(
            LoanApplicationData application,
            long presentedApprovedAmount) {
        if (application == null) {
            throw new IllegalArgumentException("application must not be null");
        }
        if (application.applicationStatus() != LoanApplicationStatus.APPROVED) {
            return DisbursementConfirmationDecision.APPLICATION_NOT_APPROVED;
        }
        if (!application.contractSigned()) {
            return DisbursementConfirmationDecision.CONTRACT_NOT_SIGNED;
        }

        // APPROVED applications always contain this value by model invariant.
        long canonicalApprovedAmount = application.approvedAmount();
        if (canonicalApprovedAmount != presentedApprovedAmount) {
            return DisbursementConfirmationDecision.APPROVED_AMOUNT_MISMATCH;
        }
        return DisbursementConfirmationDecision.ALLOWED;
    }
}
