-- Technical seed ledger table for Simulator seed foundation.
--
-- This table records which Simulator seed has already been applied.
-- It allows the seed command to run many times without creating duplicate
-- seed records.
--
-- This is not a provider fixture table, CRM data table, Core data table,
-- DMS metadata table, fault profile table, call journal table, loan
-- application table, or Saga state table.
CREATE TABLE simulator_seed_record
(
    seed_name   VARCHAR(64) PRIMARY KEY,
    description VARCHAR(256) NOT NULL,
    applied_at  TIMESTAMPTZ  NOT NULL
);
