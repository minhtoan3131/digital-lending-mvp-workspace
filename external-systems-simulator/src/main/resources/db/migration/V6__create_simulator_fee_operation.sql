-- Stores the result of each fee collection, once per fee operation ID.
-- The first call decides the result. Later calls with the same ID read this row.
-- The table does not keep account numbers or raw requests.

CREATE TABLE simulator_fee_operation
(
    fee_operation_id      UUID         NOT NULL,
    application_reference UUID         NOT NULL,
    outcome               VARCHAR(16)  NOT NULL,
    transaction_reference VARCHAR(64),
    fee_amount            BIGINT       NOT NULL,
    currency              VARCHAR(3)   NOT NULL,
    recorded_at           TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_simulator_fee_operation
        PRIMARY KEY (fee_operation_id),
    CONSTRAINT ck_simulator_fee_operation_outcome
        CHECK (outcome IN ('COLLECTED', 'DECLINED')),
    CONSTRAINT ck_simulator_fee_operation_transaction_reference
        CHECK (
            (outcome = 'COLLECTED'
                AND transaction_reference IS NOT NULL
                AND length(btrim(transaction_reference)) > 0)
            OR (outcome = 'DECLINED' AND transaction_reference IS NULL)
        ),
    CONSTRAINT ck_simulator_fee_operation_fee_amount
        CHECK (fee_amount > 0),
    CONSTRAINT ck_simulator_fee_operation_currency
        CHECK (currency = 'VND')
);

COMMENT ON TABLE simulator_fee_operation IS
    'Result of one fee collection. One row for each fee operation ID.';
COMMENT ON COLUMN simulator_fee_operation.fee_operation_id IS
    'Idempotency key sent by the caller. The primary key makes the result unique.';
COMMENT ON COLUMN simulator_fee_operation.transaction_reference IS
    'Fee transaction ID. Present only when the fee was collected.';
