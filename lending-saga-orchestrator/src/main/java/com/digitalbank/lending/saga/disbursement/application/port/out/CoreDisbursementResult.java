package com.digitalbank.lending.saga.disbursement.application.port.out;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;

/**
 * The result of one core call: sending a transfer order, or asking for its status.
 *
 * <p>{@link Booked} confirms that the money moved. {@link Rejected} confirms that the core refused
 * the transfer for good. {@link Unknown} needs a later status check. Never resend the order.</p>
 */
public sealed interface CoreDisbursementResult {

    /** The core system booked the transfer. */
    record Booked(String coreReferenceNo) implements CoreDisbursementResult {

        public Booked {
            DisbursementTransaction.requireCoreReferenceNo(coreReferenceNo);
        }
    }

    /** The core system refused the transfer for good. */
    record Rejected(String rejectionCode) implements CoreDisbursementResult {

        public Rejected {
            DisbursementTransaction.requireCoreRejectionCode(rejectionCode);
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
