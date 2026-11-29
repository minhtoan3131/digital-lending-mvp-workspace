-- next_attempt_at is the earliest time to ask the core system for the transfer status.
-- Only a transaction with an unknown core result has this time.

ALTER TABLE disbursement_transaction
    ADD COLUMN next_attempt_at TIMESTAMPTZ;

COMMENT ON COLUMN disbursement_transaction.next_attempt_at
    IS 'Earliest time of the next core status check. Set only for CORE_TIMEOUT_UNKNOWN.';

-- Old unknown rows get a time in the past, so their check is due now.
-- This update must run before the constraint below.
UPDATE disbursement_transaction
SET next_attempt_at = updated_at
WHERE execution_status = 'CORE_TIMEOUT_UNKNOWN';

ALTER TABLE disbursement_transaction
    ADD CONSTRAINT ck_disbursement_transaction_next_attempt_presence
        CHECK ((execution_status = 'CORE_TIMEOUT_UNKNOWN') = (next_attempt_at IS NOT NULL));
