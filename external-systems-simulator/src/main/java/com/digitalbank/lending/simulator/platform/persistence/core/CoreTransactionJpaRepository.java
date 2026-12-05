package com.digitalbank.lending.simulator.platform.persistence.core;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface CoreTransactionJpaRepository extends JpaRepository<CoreTransactionEntity, UUID> {

    /**
     * Inserts the row only when no row has the same client transaction reference. Returns 1
     * when it inserted, or 0 when a row already exists. It never changes an existing row.
     */
    @Modifying
    @Query(value = """
            INSERT INTO simulator_core_transaction
                (client_transaction_ref, host_transaction_id, transaction_status,
                 transaction_amount, currency_code, booked_at, rejection_code, rejected_at)
            VALUES
                (:clientTransactionRef, :hostTransactionId, :transactionStatus,
                 :transactionAmount, :currencyCode, :bookedAt, :rejectionCode, :rejectedAt)
            ON CONFLICT (client_transaction_ref) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("clientTransactionRef") UUID clientTransactionRef,
            @Param("hostTransactionId") String hostTransactionId,
            @Param("transactionStatus") String transactionStatus,
            @Param("transactionAmount") long transactionAmount,
            @Param("currencyCode") String currencyCode,
            @Param("bookedAt") Instant bookedAt,
            @Param("rejectionCode") String rejectionCode,
            @Param("rejectedAt") Instant rejectedAt);
}
