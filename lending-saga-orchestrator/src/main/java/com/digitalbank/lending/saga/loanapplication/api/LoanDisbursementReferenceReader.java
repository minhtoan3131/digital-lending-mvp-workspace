package com.digitalbank.lending.saga.loanapplication.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Finds the disbursement transaction that belongs to a loan application.
 *
 * <p>The loan application module owns this port so it can show the transaction ID in the
 * application view without depending on the disbursement module. An application has at most one
 * disbursement transaction; the database enforces this with a unique constraint.</p>
 */
public interface LoanDisbursementReferenceReader {

    /**
     * Reads the ID without locking or changing any row.
     *
     * @return the transaction ID, or empty when the customer has not confirmed a disbursement
     */
    Optional<UUID> findDisbursementTransactionId(UUID loanApplicationId);
}
