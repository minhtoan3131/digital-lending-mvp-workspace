package com.digitalbank.lending.saga.disbursement.application.port.in;

/**
 * Accepts one request to confirm the disbursement of an approved and signed loan application.
 *
 * <p>The caller must start outside a database transaction. The method returns after the request
 * is saved. It does not wait for the money to move.</p>
 */
public interface ConfirmDisbursementUseCase {

    ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command);
}
