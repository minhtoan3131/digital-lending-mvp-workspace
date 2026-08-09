-- One row is the durable underwriting intent for one loan application.

CREATE TABLE underwriting_execution
(
    id                    UUID PRIMARY KEY,
    version               BIGINT       NOT NULL,
    loan_application_id   UUID         NOT NULL,
    execution_status      VARCHAR(32)  NOT NULL,
    current_step          VARCHAR(16)  NOT NULL,
    correlation_id        UUID         NOT NULL,
    lease_owner           VARCHAR(128),
    lease_until           TIMESTAMPTZ,
    attempt_count         INTEGER      NOT NULL,
    last_outcome_category VARCHAR(32),
    last_error_code       VARCHAR(64),
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,

    CONSTRAINT fk_underwriting_execution_application
        FOREIGN KEY (loan_application_id)
            REFERENCES loan_application (id),
    CONSTRAINT uk_underwriting_execution_application
        UNIQUE (loan_application_id),
    CONSTRAINT ck_underwriting_execution_status
        CHECK (
            execution_status IN (
                                 'READY',
                                 'PROCESSING',
                                 'COMPLETED',
                                 'OPERATIONAL_FAILED'
                )
            ),
    CONSTRAINT ck_underwriting_execution_step
        CHECK (current_step IN ('AML', 'CIC', 'EKYC', 'RULE', 'COMPLETED')),
    CONSTRAINT ck_underwriting_execution_attempt
        CHECK (attempt_count >= 0),
    -- PROCESSING owns a complete lease. Every other state must release it.
    CONSTRAINT ck_underwriting_execution_lease
        CHECK (
            (
                execution_status = 'PROCESSING'
                    AND current_step <> 'COMPLETED'
                    AND lease_owner IS NOT NULL
                    AND lease_until IS NOT NULL
                )
                OR
            (
                execution_status <> 'PROCESSING'
                    AND lease_owner IS NULL
                    AND lease_until IS NULL
                )
            ),
    -- COMPLETED status and step always move together.
    CONSTRAINT ck_underwriting_execution_terminal
        CHECK (
            (execution_status = 'COMPLETED' AND current_step = 'COMPLETED')
                OR
            (execution_status <> 'COMPLETED' AND current_step <> 'COMPLETED')
            ),
    -- Operational failures keep a safe code for investigation.
    CONSTRAINT ck_underwriting_execution_operational_error
        CHECK (
            (execution_status = 'OPERATIONAL_FAILED' AND last_error_code IS NOT NULL)
                OR
            (execution_status <> 'OPERATIONAL_FAILED')
            )
);

-- The worker will frequently search READY work and expired leases.
CREATE INDEX idx_underwriting_execution_claim
    ON underwriting_execution (execution_status, lease_until, created_at);

