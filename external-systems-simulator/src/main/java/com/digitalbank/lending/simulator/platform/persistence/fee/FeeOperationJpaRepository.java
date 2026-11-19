package com.digitalbank.lending.simulator.platform.persistence.fee;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FeeOperationJpaRepository extends JpaRepository<FeeOperationEntity, UUID> {

    /**
     * Inserts the row only when no row has the same fee operation ID. Returns 1 when it
     * inserted, or 0 when a row already exists. It never changes an existing row.
     */
    @Modifying
    @Query(value = """
            INSERT INTO simulator_fee_operation
                (fee_operation_id, application_reference, outcome, transaction_reference,
                 fee_amount, currency, recorded_at)
            VALUES
                (:feeOperationId, :applicationReference, :outcome,
                 CAST(:transactionReference AS VARCHAR),
                 :feeAmount, :currency, :recordedAt)
            ON CONFLICT (fee_operation_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("feeOperationId") UUID feeOperationId,
            @Param("applicationReference") UUID applicationReference,
            @Param("outcome") String outcome,
            @Param("transactionReference") String transactionReference,
            @Param("feeAmount") long feeAmount,
            @Param("currency") String currency,
            @Param("recordedAt") Instant recordedAt
    );
}
