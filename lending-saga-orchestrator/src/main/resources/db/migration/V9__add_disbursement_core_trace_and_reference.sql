-- Adds the core transfer fields to the disbursement transaction.
-- core_trace_no is the transfer reference that we send to the core system. We create it once.
-- core_reference_no is the transaction ID that the core system returns.

ALTER TABLE disbursement_transaction
    ADD COLUMN core_trace_no     UUID,
    ADD COLUMN core_reference_no VARCHAR(64);

ALTER TABLE disbursement_transaction
    ADD CONSTRAINT uk_disbursement_transaction_core_trace
        UNIQUE (core_trace_no),
    ADD CONSTRAINT ck_disbursement_transaction_core_trace_presence
        CHECK (
            (execution_status IN ('CORE_DISBURSING', 'CORE_TIMEOUT_UNKNOWN', 'COMPLETED'))
                = (core_trace_no IS NOT NULL)
            ),
    ADD CONSTRAINT ck_disbursement_transaction_core_reference_presence
        CHECK ((execution_status = 'COMPLETED') = (core_reference_no IS NOT NULL));
