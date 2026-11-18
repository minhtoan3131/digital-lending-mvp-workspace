package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

public interface DisbursementTransactionStorePort {

    /**
     * Inserts a new transaction and writes it to the database at once. It joins the current
     * database transaction when there is one.
     *
     * @throws DuplicateDisbursementTransactionException when the loan application already has a
     * transaction
     */
    DisbursementTransaction insert(DisbursementTransaction transaction);
}
