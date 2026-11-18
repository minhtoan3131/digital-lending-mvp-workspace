package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

/**
 * Outbound port that stores disbursement transactions.
 */
public interface DisbursementTransactionStorePort {

    /**
     * Inserts a new transaction and writes it to the database at once.
     *
     * <p>The call joins the current database transaction when there is one.
     *
     * @param transaction a new transaction in {@code INIT} state with version 0
     * @return the stored transaction
     * @throws DuplicateDisbursementTransactionException when the loan
     *         application already has a transaction
     */
    DisbursementTransaction insert(DisbursementTransaction transaction);
}
