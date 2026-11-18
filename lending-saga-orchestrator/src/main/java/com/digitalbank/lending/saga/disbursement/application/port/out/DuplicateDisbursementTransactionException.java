package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * The loan application already has a disbursement transaction.
 *
 * <p>The adapter throws it only for the "one transaction per application" unique rule.</p>
 */
public final class DuplicateDisbursementTransactionException extends RuntimeException {

    public DuplicateDisbursementTransactionException(Throwable cause) {
        super("The loan application already has a disbursement transaction", cause);
    }
}
