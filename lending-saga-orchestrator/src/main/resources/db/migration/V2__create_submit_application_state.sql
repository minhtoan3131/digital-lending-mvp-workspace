-- This migration stores business data, document references, and replay data.
-- It does not store document content or call any external provider.

-- A loan application is the durable business record accepted from one customer.
-- New submissions start in PENDING_EVALUATION; later slices may change the status.
CREATE TABLE loan_application
(
    id                    UUID PRIMARY KEY,
    version               BIGINT       NOT NULL,
    customer_subject      VARCHAR(128) NOT NULL,
    cif_code              VARCHAR(32)  NOT NULL,
    product_code          VARCHAR(64)  NOT NULL,
    requested_amount      BIGINT       NOT NULL,
    approved_amount       BIGINT,
    currency              VARCHAR(3)   NOT NULL,
    term_months           INTEGER      NOT NULL,
    loan_purpose          VARCHAR(100) NOT NULL,
    settlement_account_id VARCHAR(64)  NOT NULL,
    application_status    VARCHAR(32)  NOT NULL,
    contract_signed       BOOLEAN      NOT NULL,
    contract_version      VARCHAR(64),
    contract_signed_at    TIMESTAMPTZ,
    submitted_at          TIMESTAMPTZ  NOT NULL,
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,

    CONSTRAINT ck_loan_application_subject
        CHECK (char_length(btrim(customer_subject)) BETWEEN 1 AND 128),
    CONSTRAINT ck_loan_application_cif
        CHECK (cif_code ~ '^[A-Z0-9]{6,32}$'
) ,
    CONSTRAINT ck_loan_application_product
        CHECK (product_code = 'CONSUMER_CASH_LOAN_V1'),
    CONSTRAINT ck_loan_application_requested_amount
        CHECK (requested_amount BETWEEN 10000000 AND 100000000),
    CONSTRAINT ck_loan_application_approved_amount
        CHECK (
            approved_amount IS NULL
            OR approved_amount BETWEEN 10000000 AND 100000000
        ),
    CONSTRAINT ck_loan_application_currency
        CHECK (currency = 'VND'),
    CONSTRAINT ck_loan_application_term
        CHECK (term_months IN (6, 12, 18, 24, 36)),
    CONSTRAINT ck_loan_application_purpose
        CHECK (char_length(btrim(loan_purpose)) BETWEEN 1 AND 100),
    CONSTRAINT ck_loan_application_account
        CHECK (char_length(btrim(settlement_account_id)) BETWEEN 1 AND 64),
    CONSTRAINT ck_loan_application_status
        CHECK (
            application_status IN (
                'PENDING_EVALUATION',
                'MANUAL_REVIEW',
                'APPROVED',
                'DISBURSING',
                'DISBURSED',
                'DISBURSEMENT_FAILED',
                'REJECTED'
            )
        ),
    -- approved_amount exists only after the application reaches a state
    -- where an approval decision has produced an amount.
    CONSTRAINT ck_loan_application_approved_amount_by_status
        CHECK (
            (
                application_status IN (
                    'PENDING_EVALUATION',
                    'MANUAL_REVIEW',
                    'REJECTED'
                )
                AND approved_amount IS NULL
            )
            OR
            (
                application_status IN (
                    'APPROVED',
                    'DISBURSING',
                    'DISBURSED',
                    'DISBURSEMENT_FAILED'
                )
                AND approved_amount IS NOT NULL
            )
        ),
    -- Contract fields form one unit: all are absent before signing and the
    -- version and signed time are both required after signing.
    CONSTRAINT ck_loan_application_contract
        CHECK (
            (
                contract_signed = FALSE
                AND contract_version IS NULL
                AND contract_signed_at IS NULL
            )
            OR
            (
                contract_signed = TRUE
                AND contract_version IS NOT NULL
                AND char_length(btrim(contract_version)) BETWEEN 1 AND 64
                AND contract_signed_at IS NOT NULL
            )
        ),
    CONSTRAINT ck_loan_application_time
        CHECK (
            submitted_at >= created_at
            AND updated_at >= created_at
        )
);

CREATE INDEX idx_loan_application_customer_submitted
    ON loan_application (customer_subject, submitted_at DESC);

CREATE INDEX idx_loan_application_cif_submitted
    ON loan_application (cif_code, submitted_at DESC);

-- This table stores only an opaque DMS reference and its declared type.
-- Document bytes and DMS ownership verification are outside this database.
CREATE TABLE loan_document_reference
(
    id                  UUID PRIMARY KEY,
    loan_application_id UUID        NOT NULL,
    document_id         VARCHAR(64) NOT NULL,
    document_type       VARCHAR(40) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_loan_document_application
        FOREIGN KEY (loan_application_id)
            REFERENCES loan_application (id),
    -- The same DMS document may not be attached twice to one application.
    CONSTRAINT uk_loan_document_application_document
        UNIQUE (loan_application_id, document_id),
    CONSTRAINT ck_loan_document_id
        CHECK (char_length(btrim(document_id)) BETWEEN 1 AND 64),
    CONSTRAINT ck_loan_document_type
        CHECK (
            document_type IN (
                              'IDENTITY_DOCUMENT',
                              'INCOME_PROOF',
                              'OTHER_SUPPORTING_DOCUMENT'
                )
            )
);

-- One row represents one logical client command. The logical identity is
-- principal + operation + client key, not the generated primary key.
CREATE TABLE idempotency_record
(
    id                      UUID PRIMARY KEY,
    version                 BIGINT       NOT NULL,
    principal_id            VARCHAR(128) NOT NULL,
    operation_type          VARCHAR(40)  NOT NULL,
    idempotency_key         UUID         NOT NULL,
    request_hash            VARCHAR(64)  NOT NULL,
    fingerprint_version     INTEGER      NOT NULL,
    processing_status       VARCHAR(16)  NOT NULL,
    resource_type           VARCHAR(40),
    resource_id             UUID,
    response_snapshot       JSONB,
    snapshot_schema_version INTEGER,
    expires_at              TIMESTAMPTZ,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,

    -- This unique constraint is the final protection against two concurrent
    -- requests being admitted as different executions of the same command.
    CONSTRAINT uk_idempotency_record_logical_request
        UNIQUE (principal_id, operation_type, idempotency_key),
    CONSTRAINT ck_idempotency_record_principal
        CHECK (char_length(btrim(principal_id)) BETWEEN 1 AND 128),
    CONSTRAINT ck_idempotency_record_operation
        CHECK (
            operation_type IN (
                               'SUBMIT_APPLICATION',
                               'CONFIRM_DISBURSEMENT'
                )
            ),
    CONSTRAINT ck_idempotency_record_hash
        CHECK (request_hash ~ '^[0-9a-f]{64}$'
) ,
    CONSTRAINT ck_idempotency_record_fingerprint_version
        CHECK (fingerprint_version > 0),
    CONSTRAINT ck_idempotency_record_status
        CHECK (processing_status IN ('PROCESSING', 'COMPLETED', 'FAILED')),
    CONSTRAINT ck_idempotency_record_resource_type
        CHECK (
            resource_type IS NULL
            OR resource_type IN (
                'LOAN_APPLICATION',
                'DISBURSEMENT_TRANSACTION'
            )
        ),
    CONSTRAINT ck_idempotency_record_snapshot_type
        CHECK (
            response_snapshot IS NULL
            OR jsonb_typeof(response_snapshot) = 'object'
        ),
    -- PROCESSING has no stable result. COMPLETED has a resource and replay
    -- snapshot. FAILED keeps a replayable error snapshot and may have a resource.
    CONSTRAINT ck_idempotency_record_state
        CHECK (
            (
                processing_status = 'PROCESSING'
                AND resource_type IS NULL
                AND resource_id IS NULL
                AND response_snapshot IS NULL
                AND snapshot_schema_version IS NULL
            )
            OR
            (
                processing_status = 'COMPLETED'
                AND resource_type IS NOT NULL
                AND resource_id IS NOT NULL
                AND response_snapshot IS NOT NULL
                AND snapshot_schema_version IS NOT NULL
                AND snapshot_schema_version > 0
            )
            OR
            (
                processing_status = 'FAILED'
                AND (resource_type IS NULL) = (resource_id IS NULL)
                AND response_snapshot IS NOT NULL
                AND snapshot_schema_version IS NOT NULL
                AND snapshot_schema_version > 0
            )
        ),
    CONSTRAINT ck_idempotency_record_time
        CHECK (
            updated_at >= created_at
            AND (expires_at IS NULL OR expires_at > created_at)
        )
);

-- This index supports later recovery or monitoring work that scans old records
-- by processing state. W1 creates the access path but does not add a worker.
CREATE INDEX idx_idempotency_record_status_updated
    ON idempotency_record (processing_status, updated_at);

