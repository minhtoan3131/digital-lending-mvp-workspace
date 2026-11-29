package com.digitalbank.lending.saga.disbursement.application.port.out;

public interface CheckCoreStatusPort {

    /**
     * Asks the core system if it booked a transfer. It never sends or changes a transfer. It may
     * call the identity provider and the core system, so the caller must not hold a database
     * transaction.
     *
     * <p>Every problem, also a token problem, is returned as
     * {@link CoreDisbursementResult.Unknown}. It is not thrown.</p>
     *
     * @throws IllegalArgumentException when {@code request} is null
     */
    CoreDisbursementResult check(CoreStatusRequest request);
}