package com.digitalbank.lending.saga.disbursement.domain;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;

/**
 * Business rules that decide if a disbursement can be confirmed.
 * It only reads the application and returns a decision. It has no side effects.
 *
 * <p>The workflow must check the request key first, then the owner, then this class.
 * A retry of an accepted request would fail the status check, so the key goes first.
 * A non-owner must not learn the status or the amount, so the owner check goes before this one.</p>
 */
public final class DisbursementConfirmationGuard {

    private DisbursementConfirmationGuard() {
    }

    /**
     * Returns the first rejection found, in this order: status, signed contract, amount.
     * Returns {@code ALLOWED} when all checks pass.
     *
     * @param presentedApprovedAmount the amount sent by the customer; it is only compared
     *                                with the saved amount, never paid out
     */
    public static DisbursementConfirmationDecision evaluate(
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

        // An APPROVED application always has an approved amount.
        long canonicalApprovedAmount = application.approvedAmount();
        if (canonicalApprovedAmount != presentedApprovedAmount) {
            return DisbursementConfirmationDecision.APPROVED_AMOUNT_MISMATCH;
        }
        return DisbursementConfirmationDecision.ALLOWED;
    }
}
