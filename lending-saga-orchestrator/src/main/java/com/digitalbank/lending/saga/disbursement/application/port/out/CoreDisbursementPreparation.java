package com.digitalbank.lending.saga.disbursement.application.port.out;

/**
 * The result of preparing a transfer. It has exactly two forms.
 *
 * <p>Nothing is sent to the core system while preparing.</p>
 */
public sealed interface CoreDisbursementPreparation {

    /** Everything needed to send is ready. */
    record Ready(PreparedCoreDisbursement prepared) implements CoreDisbursementPreparation {

        public Ready {
            if (prepared == null) {
                throw new IllegalArgumentException("prepared must not be null");
            }
        }
    }

    /** The adapter could not get what it needs, such as a service token. Nothing was sent. */
    record Unavailable() implements CoreDisbursementPreparation {
    }
}
