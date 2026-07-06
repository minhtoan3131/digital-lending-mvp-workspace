-- Technical call journal table for Simulator call journal foundation.
--
-- This table records logical provider calls received or handled by the
-- Simulator. It is used as durable evidence for call count verification in
-- later scenarios.
--
-- In this foundation phase, the table only provides a place to record,
-- query, and reset journal entries. Provider endpoints and provider behavior
-- are not implemented by this migration.
--
-- The journal stores logical metadata only:
-- - which provider operation was called
-- - which correlation ID the call belongs to
-- - which provider operation ID was used, when available
-- - the logical result status
-- - a short sanitized detail
-- - the time the call was recorded
--
-- This table must not store raw request bodies, raw response bodies,
-- Authorization headers, JWTs, client secrets, passwords, document binary,
-- provider raw payloads, or raw PII.
--
-- This is not a provider fixture table, financial idempotency table,
-- Core transaction state table, Fee operation state table, Saga state table,
-- Outbox table, DLQ table, or HTTP admin endpoint.

CREATE TABLE simulator_call_journal
(
    id             UUID PRIMARY KEY,
    call_name      VARCHAR(64) NOT NULL,
    correlation_id UUID,
    operation_id   VARCHAR(128),
    result_status  VARCHAR(32) NOT NULL,
    detail         VARCHAR(256),
    recorded_at    TIMESTAMPTZ NOT NULL
);
