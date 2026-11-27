package com.digitalbank.lending.saga.disbursement.application.port.out;

public interface DisburseThroughCorePort {

    /**
     * Gets what {@link #send} needs, such as a service token. It does not call the core system.
     * It may call the identity provider, so the caller must not hold a database transaction.
     */
    CoreDisbursementPreparation prepare();

    /**
     * Sends the transfer order to the core system. The caller must not hold a database transaction
     * and must never send the same order twice.
     *
     * <p>A problem after the send starts is returned as {@link CoreDisbursementResult.Unknown}.
     * It is not thrown.</p>
     *
     * @throws IllegalArgumentException when {@code prepared} was not made by the same adapter
     */
    CoreDisbursementResult send(PreparedCoreDisbursement prepared, CoreDisbursementRequest request);
}
