package com.digitalbank.lending.saga.disbursement.application.port.in;

/**
 * The confirmed amount is not the approved amount.
 *
 * <p>The message has no amount, so it is safe to log.</p>
 */
public final class DisbursementConfirmationInvalidException extends RuntimeException {

    public DisbursementConfirmationInvalidException() {
        super("The disbursement confirmation is not valid.");
    }
}
