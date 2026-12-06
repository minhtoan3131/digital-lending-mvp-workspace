-- Marks a disbursement transaction that stopped automatic work and waits for an operator.
-- The flag keeps execution_status, so the status still shows the step where the work stopped.

ALTER TABLE disbursement_transaction
    ADD COLUMN operator_review_reason VARCHAR(32),
    ADD COLUMN operator_review_at     TIMESTAMPTZ;

ALTER TABLE disbursement_transaction
    ADD CONSTRAINT ck_disbursement_transaction_operator_review_pair
        CHECK ((operator_review_reason IS NULL) = (operator_review_at IS NULL)),
    -- Each reason belongs to the only status where it can happen.
    ADD CONSTRAINT ck_disbursement_transaction_operator_review_reason
        CHECK (
            operator_review_reason IS NULL
                OR (operator_review_reason = 'CORE_OUTCOME_UNRESOLVED'
                    AND execution_status = 'CORE_TIMEOUT_UNKNOWN')
                OR (operator_review_reason IN ('FEE_REFUND_UNCONFIRMED', 'FEE_REFUND_REQUEST_REJECTED')
                    AND execution_status = 'FEE_REFUNDING')
            ),
    -- A worker never holds a transaction that waits for an operator.
    ADD CONSTRAINT ck_disbursement_transaction_operator_review_lease
        CHECK (operator_review_reason IS NULL OR lease_owner IS NULL);

COMMENT ON COLUMN disbursement_transaction.operator_review_reason
    IS 'Set when automatic work stopped. Workers skip the row until an operator clears it.';
