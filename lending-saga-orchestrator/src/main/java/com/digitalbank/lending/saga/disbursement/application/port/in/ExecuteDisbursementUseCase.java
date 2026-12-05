package com.digitalbank.lending.saga.disbursement.application.port.in;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

public interface ExecuteDisbursementUseCase {

    /**
     * Runs the next step of a claimed transaction and saves the result. A new transaction
     * collects its fee. A transaction with the fee collected is sent to the core system. A
     * transaction whose core transfer has started only asks the core system for its status.
     * A transaction waiting for a refund tries to refund the original fee.
     *
     * <p>The caller must not hold a database transaction. A call to another system runs outside
     * any transaction. A fee system that asks for a retry saves nothing, so the lease ends later
     * and another claim retries. An unknown core result is saved with the time of the next
     * check.</p>
     *
     * @throws com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException
     * when the worker no longer holds the transaction
     */
    void execute(DisbursementTransaction claimedTransaction);
}
