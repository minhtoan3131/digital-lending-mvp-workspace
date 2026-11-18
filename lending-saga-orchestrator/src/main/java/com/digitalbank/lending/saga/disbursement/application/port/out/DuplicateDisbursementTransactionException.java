package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * Tells that the loan application already has a disbursement transaction.
 *
 * <p>The adapter throws it only for the "one transaction per application"
 * unique rule. Other database errors keep their own type.
 */
public final class DuplicateDisbursementTransactionException extends RuntimeException {

    public DuplicateDisbursementTransactionException(Throwable cause) {
        super("The loan application already has a disbursement transaction", cause);
    }
}
