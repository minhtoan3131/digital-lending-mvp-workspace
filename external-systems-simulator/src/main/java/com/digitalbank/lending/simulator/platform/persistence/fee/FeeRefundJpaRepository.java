package com.digitalbank.lending.simulator.platform.persistence.fee;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface FeeRefundJpaRepository extends Repository<FeeRefundEntity, UUID> {

    @Query("""
            SELECT refund.refundReference
            FROM FeeRefundEntity refund
            WHERE refund.refundOperationId = :refundId
            """)
    Optional<String> findReference(@Param("refundId") UUID refundOperationId);

    @Modifying
    @Query(value = """
            INSERT INTO simulator_fee_refund
                (refund_operation_id, fee_operation_id, application_reference,
                 refund_reference, refund_amount, currency, recorded_at)
            VALUES
                (:refundId, :feeId, :applicationReference, :reference, :amount, :currency,
                 :recordedAt)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("refundId") UUID refundOperationId,
            @Param("feeId") UUID feeOperationId,
            @Param("applicationReference") UUID applicationReference,
            @Param("reference") String reference,
            @Param("amount") long amount,
            @Param("currency") String currency,
            @Param("recordedAt") Instant recordedAt);
}
