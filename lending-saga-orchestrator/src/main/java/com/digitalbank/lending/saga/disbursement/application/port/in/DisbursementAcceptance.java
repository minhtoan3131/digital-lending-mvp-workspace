package com.digitalbank.lending.saga.disbursement.application.port.in;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * The stable result of an accepted confirmation. It is safe to store for replay.
 *
 * <p>Request data such as the correlation ID does not belong here.</p>
 */
public record DisbursementAcceptance(
        UUID loanApplicationId,
        UUID disbursementTransactionId,
        LoanApplicationStatus applicationStatus,
        Instant acceptedAt) {

    public DisbursementAcceptance {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (disbursementTransactionId == null) {
            throw new IllegalArgumentException("disbursementTransactionId must not be null");
        }
        if (applicationStatus != LoanApplicationStatus.DISBURSING) {
            throw new IllegalArgumentException("applicationStatus must be DISBURSING");
        }
        if (acceptedAt == null) {
            throw new IllegalArgumentException("acceptedAt must not be null");
        }
    }
}
