package com.digitalbank.lending.simulator.platform.persistence.core;

import com.digitalbank.lending.simulator.core.CoreTransaction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "simulator_core_transaction")
class CoreTransactionEntity {

    @Id
    @Column(name = "client_transaction_ref", nullable = false, updatable = false)
    private UUID clientTransactionRef;

    @Column(name = "host_transaction_id", updatable = false, length = 64)
    private String hostTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_status", nullable = false, updatable = false, length = 16)
    private CoreTransaction.Status status;

    @Column(name = "transaction_amount", nullable = false, updatable = false)
    private long transactionAmount;

    @Column(name = "currency_code", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Column(name = "booked_at", updatable = false)
    private Instant bookedAt;

    @Column(name = "rejection_code", updatable = false, length = 32)
    private String rejectionCode;

    @Column(name = "rejected_at", updatable = false)
    private Instant rejectedAt;

    protected CoreTransactionEntity() {
    }

    CoreTransaction toTransaction() {
        return new CoreTransaction(
                clientTransactionRef,
                hostTransactionId,
                status,
                transactionAmount,
                currencyCode,
                bookedAt,
                rejectionCode,
                rejectedAt);
    }
}
