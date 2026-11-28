package com.digitalbank.lending.saga.disbursement.application.port.in;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import java.util.Optional;

public interface ClaimDisbursementTransactionUseCase {

    /**
     * Gives the oldest transaction that waits for a step to the worker, or returns empty when
     * there is none. A returned transaction has a committed lease.
     */
    Optional<DisbursementTransaction> claimNext(ClaimDisbursementTransactionCommand command);
}
