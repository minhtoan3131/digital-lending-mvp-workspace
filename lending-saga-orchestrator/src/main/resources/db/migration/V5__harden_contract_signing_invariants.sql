-- Tighten the contract version rules without changing the existing columns.
-- The migration fails before replacing the constraint when legacy data does
-- not satisfy the public contract.
DO
$$
BEGIN
    IF
EXISTS (
        SELECT 1
        FROM loan_application
        WHERE NOT (
            (
                contract_signed = FALSE
                AND contract_version IS NULL
                AND contract_signed_at IS NULL
            )
            OR
            (
                contract_signed = TRUE
                AND contract_version IS NOT NULL
                AND contract_version = btrim(contract_version)
                AND char_length(contract_version) BETWEEN 1 AND 16
                AND contract_version ~ '^[0-9]+[.][0-9]+$'
                AND contract_signed_at IS NOT NULL
            )
        )
    ) THEN
        RAISE EXCEPTION
            'Existing loan application contract data is invalid';
END IF;
END;
$$;

ALTER TABLE loan_application
DROP
CONSTRAINT ck_loan_application_contract;

ALTER TABLE loan_application
    ADD CONSTRAINT ck_loan_application_contract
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
                    AND contract_version = btrim(contract_version)
                    AND char_length(contract_version) BETWEEN 1 AND 16
                    AND contract_version ~ '^[0-9]+[.][0-9]+$'
                AND contract_signed_at IS NOT NULL
                )
            );
