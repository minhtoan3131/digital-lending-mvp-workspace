package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

/**
 * The result of one core call: sending a transfer order, or asking for its status. It has exactly
 * two forms.
 *
 * <p>Only {@link Booked} means the core system booked the transfer. Every other case is
 * {@link Unknown}. The order must never be sent again.</p>
 */
public sealed interface CoreDisbursementResult {

    /** The core system booked the transfer. */
    record Booked(String coreReferenceNo) implements CoreDisbursementResult {

        public Booked {
            DisbursementTransaction.requireCoreReferenceNo(coreReferenceNo);
        }
    }

    /** The core system may or may not have booked the transfer. */
    record Unknown(CoreDisbursementUnknownReason reason) implements CoreDisbursementResult {

        public Unknown {
            if (reason == null) {
                throw new IllegalArgumentException("reason must not be null");
            }
        }
    }
}
