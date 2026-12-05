-- Keeps the original fee and core trace when a definitive rejection requires a refund.
ALTER TABLE disbursement_transaction
    ADD COLUMN core_rejection_code VARCHAR(32),
    ADD COLUMN refund_operation_id UUID,
    ADD COLUMN fee_refund_ref VARCHAR(64),
    DROP CONSTRAINT ck_disbursement_transaction_status,
    DROP CONSTRAINT ck_disbursement_transaction_failure_reason_value,
    DROP CONSTRAINT ck_disbursement_transaction_fee_ref,
    DROP CONSTRAINT ck_disbursement_transaction_core_trace_presence;

ALTER TABLE disbursement_transaction
    ADD CONSTRAINT ck_disbursement_transaction_status
        CHECK (execution_status IN (
            'INIT', 'FEE_COLLECTED', 'CORE_DISBURSING', 'CORE_TIMEOUT_UNKNOWN',
            'FEE_REFUNDING', 'COMPLETED', 'FAILED'
        )),
    ADD CONSTRAINT ck_disbursement_transaction_failure_reason_value
        CHECK (failure_reason IS NULL OR failure_reason IN (
            'FEE_COLLECTION_DEFINITIVE_FAILURE', 'CORE_REJECTED_FEE_REFUNDED'
        )),
    -- A missing reason must act like false, not NULL, in each presence check.
    ADD CONSTRAINT ck_disbursement_transaction_fee_ref
        CHECK (
            (execution_status NOT IN (
                'FEE_COLLECTED', 'CORE_DISBURSING', 'CORE_TIMEOUT_UNKNOWN',
                'FEE_REFUNDING', 'COMPLETED'
            ) AND failure_reason IS DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
            OR fee_transaction_ref IS NOT NULL
        ),
    ADD CONSTRAINT ck_disbursement_transaction_core_trace_presence
        CHECK (
            (execution_status IN (
                'CORE_DISBURSING', 'CORE_TIMEOUT_UNKNOWN', 'FEE_REFUNDING', 'COMPLETED'
            ) OR failure_reason IS NOT DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
            = (core_trace_no IS NOT NULL)
        ),
    ADD CONSTRAINT uk_disbursement_transaction_refund_operation
        UNIQUE (refund_operation_id),
    ADD CONSTRAINT ck_disbursement_transaction_core_rejection_presence
        CHECK (
            (execution_status = 'FEE_REFUNDING'
                OR failure_reason IS NOT DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
            = (core_rejection_code IS NOT NULL)
        ),
    ADD CONSTRAINT ck_disbursement_transaction_refund_operation_presence
        CHECK (
            (execution_status = 'FEE_REFUNDING'
                OR failure_reason IS NOT DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
            = (refund_operation_id IS NOT NULL)
        ),
    ADD CONSTRAINT ck_disbursement_transaction_fee_refund_ref_presence
        CHECK (
            (failure_reason IS NOT DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
            = (fee_refund_ref IS NOT NULL)
        );

COMMENT ON COLUMN disbursement_transaction.refund_operation_id
    IS 'Created with the core rejection and reused for every refund attempt.';
