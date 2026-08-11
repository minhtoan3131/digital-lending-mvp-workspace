-- Strengthens database protection for durable underwriting state.
-- Application validation remains the first guard; these constraints protect
-- the table from invalid direct writes and future persistence mistakes.

ALTER TABLE underwriting_execution
    ADD CONSTRAINT ck_underwriting_execution_version
        CHECK (version >= 0),
    ADD CONSTRAINT ck_underwriting_execution_time_order
        CHECK (updated_at >= created_at),
    ADD CONSTRAINT ck_underwriting_execution_terminal_outcome
        CHECK (
            execution_status NOT IN ('COMPLETED', 'OPERATIONAL_FAILED')
                OR last_outcome_category IS NOT NULL
            ),
    ADD CONSTRAINT ck_underwriting_execution_lease_owner_text
        CHECK (
            lease_owner IS NULL
                OR (
                    lease_owner <> ''
                    AND lease_owner = btrim(lease_owner)
                )
            ),
    ADD CONSTRAINT ck_underwriting_execution_safe_outcome
        CHECK (
            last_outcome_category IS NULL
                OR last_outcome_category ~ '^[A-Z][A-Z0-9_]{0,31}$'
            ),
    ADD CONSTRAINT ck_underwriting_execution_safe_error
        CHECK (
            last_error_code IS NULL
                OR last_error_code ~ '^[A-Z][A-Z0-9_]{0,63}$'
            );

-- V3 required an error code for OPERATIONAL_FAILED, but it did not forbid an
-- error code in other states. Replace the one-way rule with an exact match.
ALTER TABLE underwriting_execution
DROP CONSTRAINT ck_underwriting_execution_operational_error,
    ADD CONSTRAINT ck_underwriting_execution_operational_error
        CHECK (
            (execution_status = 'OPERATIONAL_FAILED')
                = (last_error_code IS NOT NULL)
            );

