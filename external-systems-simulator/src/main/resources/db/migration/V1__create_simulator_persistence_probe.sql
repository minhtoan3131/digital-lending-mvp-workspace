-- Technical probe table for Simulator persistence foundation.
--
-- This table proves that Flyway, PostgreSQL, JPA, and transaction tests can
-- run against simulator_db.
--
-- This is not a provider fixture table, fault profile table, call journal
-- table, DMS metadata table, Fee transaction table, Core transaction table,
-- or Saga business state table.

CREATE TABLE simulator_persistence_probe
(
    id         UUID PRIMARY KEY,
    name       VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);
