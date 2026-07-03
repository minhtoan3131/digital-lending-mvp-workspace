-- Technical table used only to prove Saga persistence foundation.
-- It verifies Flyway, JPA, transaction rollback, optimistic locking,
-- Clock, and IdGenerator without creating real business schema.

CREATE TABLE persistence_probe
(
    id         UUID PRIMARY KEY,
    version    BIGINT      NOT NULL,
    name       VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
