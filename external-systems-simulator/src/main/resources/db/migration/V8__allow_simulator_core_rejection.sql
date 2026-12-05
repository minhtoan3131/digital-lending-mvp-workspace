-- Store both possible final Core outcomes under the same client reference.
ALTER TABLE simulator_core_transaction
    ADD COLUMN rejection_code VARCHAR(32),
    ADD COLUMN rejected_at TIMESTAMPTZ,
    ALTER COLUMN host_transaction_id DROP NOT NULL,
    ALTER COLUMN booked_at DROP NOT NULL,
    DROP CONSTRAINT ck_simulator_core_transaction_status;

ALTER TABLE simulator_core_transaction
    ADD CONSTRAINT ck_simulator_core_transaction_status
        CHECK (transaction_status IN ('BOOKED', 'REJECTED')),
    ADD CONSTRAINT ck_simulator_core_transaction_outcome
        CHECK (
            (transaction_status = 'BOOKED'
                AND host_transaction_id IS NOT NULL
                AND booked_at IS NOT NULL
                AND rejection_code IS NULL
                AND rejected_at IS NULL)
            OR
            (transaction_status = 'REJECTED'
                AND host_transaction_id IS NULL
                AND booked_at IS NULL
                AND rejection_code IS NOT NULL
                AND rejection_code ~ '[^[:space:]]'
                AND rejected_at IS NOT NULL)
        );

COMMENT ON TABLE simulator_core_transaction IS
    'The first final Core outcome for each client transaction reference.';
COMMENT ON COLUMN simulator_core_transaction.host_transaction_id IS
    'Unique transaction ID for booked transfers. It is absent for rejected transfers.';
COMMENT ON COLUMN simulator_core_transaction.rejection_code IS
    'Reason given by Core for rejecting the transfer.';
COMMENT ON COLUMN simulator_core_transaction.rejected_at IS
    'Time when Core rejected the transfer.';
