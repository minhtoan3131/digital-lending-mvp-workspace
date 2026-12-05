package com.digitalbank.lending.simulator.platform.persistence.fee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Maps the fields read for a replay. The native insert writes the complete refund row. */
@Entity
@Table(name = "simulator_fee_refund")
class FeeRefundEntity {

    @Id
    @Column(name = "refund_operation_id", nullable = false, updatable = false)
    private UUID refundOperationId;

    @Column(name = "refund_reference", nullable = false, updatable = false, length = 64)
    private String refundReference;

    protected FeeRefundEntity() {
    }
}
