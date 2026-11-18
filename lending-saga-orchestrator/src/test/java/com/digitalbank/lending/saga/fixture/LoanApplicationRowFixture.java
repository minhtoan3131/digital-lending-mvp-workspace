package com.digitalbank.lending.saga.fixture;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Inserts loan application rows with SQL for database tests.
 */
public final class LoanApplicationRowFixture {

    private static final Instant NOW = Instant.parse("2026-11-17T10:00:00Z");

    private LoanApplicationRowFixture() {
    }

    /**
     * Inserts an APPROVED application with a signed contract and 50,000,000 VND approved.
     * The owner is customer-user-001.
     */
    public static void insertApprovedSigned(JdbcTemplate jdbcTemplate, UUID loanApplicationId) {
        insertApprovedSigned(jdbcTemplate, loanApplicationId, "customer-user-001", "CIF000001");
    }

    /**
     * Same as above, for the given owner.
     */
    public static void insertApprovedSigned(
            JdbcTemplate jdbcTemplate,
            UUID loanApplicationId,
            String customerSubject,
            String cifCode) {
        jdbcTemplate.update(
                """
                INSERT INTO loan_application (
                    id, version, customer_subject, cif_code, product_code,
                    requested_amount, approved_amount, currency, term_months,
                    loan_purpose, settlement_account_id, application_status,
                    contract_signed, contract_version, contract_signed_at,
                    submitted_at, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                loanApplicationId,
                0L,
                customerSubject,
                cifCode,
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                50_000_000L,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                "APPROVED",
                true,
                "1.0",
                Timestamp.from(NOW),
                Timestamp.from(NOW),
                Timestamp.from(NOW),
                Timestamp.from(NOW));

        // The application needs one document, or findById cannot build LoanApplicationData.
        jdbcTemplate.update(
                """
                INSERT INTO loan_document_reference (
                    id, loan_application_id, document_id, document_type, created_at
                )
                VALUES (?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                loanApplicationId,
                "DMS-OBJ-1",
                "INCOME_PROOF",
                Timestamp.from(NOW));
    }
}
