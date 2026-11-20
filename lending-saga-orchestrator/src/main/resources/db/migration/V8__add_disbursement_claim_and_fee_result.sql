-- Adds the worker lease and the fee result to the disbursement transaction.
-- A lease is the right of one worker to process the transaction until lease_until.

ALTER TABLE disbursement_transaction
    ADD COLUMN lease_owner         VARCHAR(128),
    ADD COLUMN lease_until         TIMESTAMPTZ,
    -- Rows that exist before this migration start with 0 attempts.
    ADD COLUMN attempt_count       INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN fee_transaction_ref VARCHAR(64),
    ADD COLUMN failure_reason      VARCHAR(64);

ALTER TABLE disbursement_transaction
    ADD CONSTRAINT ck_disbursement_transaction_attempt
        CHECK (attempt_count >= 0),
    -- A lease always has an owner and an end time together.
    ADD CONSTRAINT ck_disbursement_transaction_lease_pair
        CHECK (
            (lease_owner IS NULL AND lease_until IS NULL)
                OR
            (lease_owner IS NOT NULL AND lease_until IS NOT NULL)
            ),
    -- A finished transaction never holds a lease.
    ADD CONSTRAINT ck_disbursement_transaction_lease_finished
        CHECK (
            execution_status NOT IN ('COMPLETED', 'FAILED')
                OR lease_owner IS NULL
            ),
    -- After the fee is collected, the fee transaction reference must exist.
    ADD CONSTRAINT ck_disbursement_transaction_fee_ref
        CHECK (
            execution_status NOT IN (
                                     'FEE_COLLECTED',
                                     'CORE_DISBURSING',
                                     'CORE_TIMEOUT_UNKNOWN',
                                     'COMPLETED'
                )
                OR fee_transaction_ref IS NOT NULL
            ),
    -- The failure reason exists if and only if the transaction is FAILED.
    ADD CONSTRAINT ck_disbursement_transaction_failure_reason_presence
        CHECK ((execution_status = 'FAILED') = (failure_reason IS NOT NULL)),
    ADD CONSTRAINT ck_disbursement_transaction_failure_reason_value
        CHECK (
            failure_reason IS NULL
                OR failure_reason IN ('FEE_COLLECTION_DEFINITIVE_FAILURE')
            );

-- The worker often looks for new transactions with a free or ended lease.
CREATE INDEX idx_disbursement_transaction_claim
    ON disbursement_transaction (execution_status, lease_until, created_at);
