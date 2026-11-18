-- One row is the disbursement ticket for one loan application.
-- The row has no amount column. The approved amount stays on loan_application.

CREATE TABLE disbursement_transaction
(
    id                  UUID PRIMARY KEY,
    version             BIGINT      NOT NULL,
    loan_application_id UUID        NOT NULL,
    execution_status    VARCHAR(32) NOT NULL,
    fee_operation_id    UUID        NOT NULL,
    correlation_id      UUID        NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_disbursement_transaction_application
        FOREIGN KEY (loan_application_id)
            REFERENCES loan_application (id),
    -- One ticket per application, also after a failure.
    -- The Java adapter reads this constraint name. Do not rename it.
    CONSTRAINT uk_disbursement_transaction_application
        UNIQUE (loan_application_id),
    -- The fee operation ID is created once and is never reused.
    CONSTRAINT uk_disbursement_transaction_fee_operation
        UNIQUE (fee_operation_id),
    CONSTRAINT ck_disbursement_transaction_status
        CHECK (
            execution_status IN (
                                 'INIT',
                                 'FEE_COLLECTED',
                                 'CORE_DISBURSING',
                                 'CORE_TIMEOUT_UNKNOWN',
                                 'COMPLETED',
                                 'FAILED'
                )
            )
);
