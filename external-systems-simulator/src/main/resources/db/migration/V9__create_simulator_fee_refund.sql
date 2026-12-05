-- Stores at most one refund for each original fee operation.
-- A retry with the same refund operation ID reads the original result.
-- The table does not keep account numbers or raw requests.

CREATE TABLE simulator_fee_refund
(
    refund_operation_id   UUID        NOT NULL,
    fee_operation_id      UUID        NOT NULL,
    application_reference UUID        NOT NULL,
    refund_reference      VARCHAR(64) NOT NULL,
    refund_amount         BIGINT      NOT NULL,
    currency              VARCHAR(3)  NOT NULL,
    recorded_at           TIMESTAMPTZ NOT NULL,

    CONSTRAINT pk_simulator_fee_refund
        PRIMARY KEY (refund_operation_id),
    CONSTRAINT uq_simulator_fee_refund_fee_operation
        UNIQUE (fee_operation_id),
    CONSTRAINT fk_simulator_fee_refund_fee_operation
        FOREIGN KEY (fee_operation_id) REFERENCES simulator_fee_operation (fee_operation_id),
    CONSTRAINT ck_simulator_fee_refund_reference
        CHECK (refund_reference ~ '[^[:space:]]'),
    CONSTRAINT ck_simulator_fee_refund_amount
        CHECK (refund_amount > 0),
    CONSTRAINT ck_simulator_fee_refund_currency
        CHECK (currency = 'VND')
);

COMMENT ON TABLE simulator_fee_refund IS
    'Result of a full fee refund. At most one refund per original fee operation.';
COMMENT ON COLUMN simulator_fee_refund.refund_operation_id IS
    'Idempotency key sent by the caller. Retries return the result of this operation.';
COMMENT ON COLUMN simulator_fee_refund.fee_operation_id IS
    'Original fee collection. The unique constraint prevents a second refund.';
COMMENT ON COLUMN simulator_fee_refund.refund_reference IS
    'Refund transaction ID returned to the caller.';
