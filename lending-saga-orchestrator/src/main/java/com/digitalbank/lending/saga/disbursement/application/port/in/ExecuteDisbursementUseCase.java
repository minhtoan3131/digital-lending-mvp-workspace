package com.digitalbank.lending.saga.disbursement.application.port.in;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

public interface ExecuteDisbursementUseCase {

    /**
     * Collects the fee for a claimed new transaction and saves the result.
     *
     * <p>The caller must not hold a database transaction. The fee call runs outside any
     * transaction. A fee system that asks for a retry saves nothing, so the lease ends later and
     * another claim retries.</p>
     *
     * @throws com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException
     * when the worker no longer holds the transaction
     */
    void execute(DisbursementTransaction claimedTransaction);
}
