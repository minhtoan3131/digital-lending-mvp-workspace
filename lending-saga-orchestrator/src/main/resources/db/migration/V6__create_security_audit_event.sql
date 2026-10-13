-- Stores immutable, sanitized security events owned by the Saga.
-- The table must not contain tokens, OTP values, raw request bodies,
-- CIF values, provider responses, exception messages, or stack traces.
CREATE TABLE security_audit_event
(
    security_audit_event_id UUID PRIMARY KEY,
    event_type              VARCHAR(64)  NOT NULL,
    principal_type          VARCHAR(16)  NOT NULL,
    principal_id            VARCHAR(128) NOT NULL,
    action                  VARCHAR(64)  NOT NULL,
    resource_type           VARCHAR(64),
    resource_id             UUID,
    outcome                 VARCHAR(16)  NOT NULL,
    reason_code             VARCHAR(64)  NOT NULL,
    correlation_id          UUID         NOT NULL,
    evidence_reference      VARCHAR(128),
    payload                 JSONB        NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL,

    -- Event values are a closed vocabulary. Free-text event names are rejected.
    CONSTRAINT ck_security_audit_event_type
        CHECK (event_type IN (
                              'RESOURCE_OWNERSHIP_VIOLATION',
                              'APPLICATION_STATE_GUARD_REJECTED',
                              'APPROVED_AMOUNT_TAMPERING',
                              'BACKEND_AUTHORITATIVE_FIELD_REJECTED'
            )),
    CONSTRAINT ck_security_audit_principal_type
        CHECK (principal_type = 'CUSTOMER'),
    CONSTRAINT ck_security_audit_principal_id
        CHECK (
            principal_id = btrim(principal_id)
                AND char_length(principal_id) BETWEEN 1 AND 128
            ),
    CONSTRAINT ck_security_audit_action
        CHECK (action IN (
            'READ_APPLICATION',
            'SIGN_CONTRACT',
            'CONFIRM_DISBURSEMENT',
            'SUBMIT_APPLICATION'
            )
) ,
    CONSTRAINT ck_security_audit_resource_type
        CHECK (
            resource_type IS NULL
            OR resource_type = 'LOAN_APPLICATION'
        ),
    -- A resource reference is meaningful only when both parts are present.
    CONSTRAINT ck_security_audit_resource_pair
        CHECK ((resource_type IS NULL) = (resource_id IS NULL)),
    CONSTRAINT ck_security_audit_outcome
        CHECK (outcome = 'REJECTED'),
    CONSTRAINT ck_security_audit_reason
        CHECK (reason_code IN (
            'OWNERSHIP_MISMATCH',
            'APPLICATION_NOT_APPROVED',
            'CONTRACT_NOT_SIGNED',
            'CONTRACT_VERSION_CONFLICT',
            'APPROVED_AMOUNT_MISMATCH',
            'BACKEND_AUTHORITATIVE_FIELD_PRESENT'
        )),
    CONSTRAINT ck_security_audit_evidence_reference
        CHECK (
            evidence_reference IS NULL
            OR (
                evidence_reference = btrim(evidence_reference)
                AND char_length(evidence_reference) BETWEEN 1 AND 128
            )
        ),
    -- Arrays, strings, numbers and JSON null are not valid audit payloads.
    CONSTRAINT ck_security_audit_payload
        CHECK (jsonb_typeof(payload) = 'object')
);

-- Supports chronological investigation by event type.
CREATE INDEX idx_security_audit_event_type_created
    ON security_audit_event (event_type, created_at DESC);

-- Supports chronological investigation for one protected resource.
CREATE INDEX idx_security_audit_resource_created
    ON security_audit_event (resource_type, resource_id, created_at DESC);
