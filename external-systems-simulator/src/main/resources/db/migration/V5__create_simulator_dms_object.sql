-- Provider-side metadata for documents stored by the DMS Simulator.
-- Binary content is stored on the configured filesystem, not in PostgreSQL.

CREATE TABLE simulator_dms_object
(
    document_reference VARCHAR(64) PRIMARY KEY,
    owner_customer_no  VARCHAR(64)  NOT NULL,
    document_type      VARCHAR(32)  NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    content_type       VARCHAR(64)  NOT NULL,
    size_bytes         BIGINT       NOT NULL,
    checksum_sha256    VARCHAR(64)  NOT NULL,
    storage_key        VARCHAR(128) NOT NULL UNIQUE,
    stored_at          TIMESTAMPTZ  NOT NULL,

    CONSTRAINT ck_simulator_dms_object_document_type
        CHECK (document_type IN (
                                 'IDENTITY_DOCUMENT',
                                 'INCOME_PROOF',
                                 'OTHER_SUPPORTING_DOCUMENT'
            )),
    CONSTRAINT ck_simulator_dms_object_content_type
        CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    CONSTRAINT ck_simulator_dms_object_size
        CHECK (size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_simulator_dms_object_checksum
        CHECK (checksum_sha256 ~ '^[0-9a-f]{64}$'
)
    );

CREATE INDEX idx_simulator_dms_object_owner
    ON simulator_dms_object (owner_customer_no);
