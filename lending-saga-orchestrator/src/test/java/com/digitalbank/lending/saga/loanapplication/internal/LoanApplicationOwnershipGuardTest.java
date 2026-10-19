package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the rule that subject and CIF must both match one application.
 */
class LoanApplicationOwnershipGuardTest {

    private static final String SUBJECT = "customer-user-001";
    private static final String CIF = "CIF000001";

    @Test
    void isOwnedBy_ShouldReturnTrue_WhenSubjectAndCifBothMatch() {
        assertThat(LoanApplicationOwnershipGuard.isOwnedBy(
                application(),
                SUBJECT,
                CIF)).isTrue();
    }

    @Test
    void isOwnedBy_ShouldReturnFalse_WhenSubjectDoesNotMatch() {
        assertThat(LoanApplicationOwnershipGuard.isOwnedBy(
                application(),
                "customer-user-999",
                CIF)).isFalse();
    }

    @Test
    void isOwnedBy_ShouldReturnFalse_WhenCifDoesNotMatch() {
        assertThat(LoanApplicationOwnershipGuard.isOwnedBy(
                application(),
                SUBJECT,
                "CIF999999")).isFalse();
    }

    @Test
    void isOwnedBy_ShouldReturnFalse_WhenBothValuesDoNotMatch() {
        assertThat(LoanApplicationOwnershipGuard.isOwnedBy(
                application(),
                "customer-user-999",
                "CIF999999")).isFalse();
    }

    private static LoanApplicationData application() {
        Instant time = Instant.parse("2026-10-18T03:00:00Z");
        return new LoanApplicationData(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                SUBJECT,
                CIF,
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                50_000_000L,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                LoanApplicationStatus.APPROVED,
                false,
                null,
                null,
                time,
                0,
                time,
                time,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-1",
                        LoanDocumentType.INCOME_PROOF,
                        time)));
    }
}
