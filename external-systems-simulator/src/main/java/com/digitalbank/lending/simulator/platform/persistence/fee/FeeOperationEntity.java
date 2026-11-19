package com.digitalbank.lending.simulator.platform.persistence.fee;

import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "simulator_fee_operation")
class FeeOperationEntity {

    @Id
    @Column(name = "fee_operation_id", nullable = false, updatable = false)
    private UUID feeOperationId;

    @Column(name = "application_reference", nullable = false, updatable = false)
    private UUID applicationReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, updatable = false, length = 16)
    private FeeOperationOutcome.Outcome outcome;

    @Column(name = "transaction_reference", updatable = false, length = 64)
    private String transactionReference;

    @Column(name = "fee_amount", nullable = false, updatable = false)
    private long feeAmount;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private String currency;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    protected FeeOperationEntity() {
    }

    FeeOperationOutcome toOutcome() {
        return new FeeOperationOutcome(
                feeOperationId,
                applicationReference,
                outcome,
                transactionReference,
                feeAmount,
                currency,
                recordedAt
        );
    }
}
