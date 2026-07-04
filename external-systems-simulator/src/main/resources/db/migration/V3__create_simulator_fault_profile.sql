-- Technical active fault profile table for Simulator fault profile foundation.
--
-- This table stores the currently active Simulator fault profile in
-- simulator_db. The profile is durable, so it can survive application restart.
--
-- In this foundation phase, there is only one global active profile for the
-- whole Simulator. The row uses profile_key = 'ACTIVE'.
--
-- The default profile is NONE, which means no simulator fault profile is
-- active.
--
-- This table does not implement provider behavior by itself. It does not make
-- CRM, Core, DMS, AML, CIC, eKYC, Rule, or Fee return errors yet.
--
-- This is not a provider fixture table, fault sequence table, call journal

CREATE TABLE simulator_fault_profile
(
    profile_key    VARCHAR(32) PRIMARY KEY,
    active_profile VARCHAR(64)  NOT NULL,
    description    VARCHAR(256) NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL
);

INSERT INTO simulator_fault_profile (profile_key,
                                     active_profile,
                                     description,
                                     updated_at)
VALUES ('ACTIVE',
        'NONE',
        'No simulator fault profile is active.',
        CURRENT_TIMESTAMP);
