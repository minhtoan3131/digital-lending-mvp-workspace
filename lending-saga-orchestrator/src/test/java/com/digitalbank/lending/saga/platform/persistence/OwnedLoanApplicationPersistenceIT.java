package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies compound ownership lookup with PostgreSQL and the real JPA mapping.
 *
 * <p>A missing ID and every ownership mismatch must produce the same empty
 * result. The test does not expose which predicate failed.</p>
 */
class OwnedLoanApplicationPersistenceIT extends AbstractSagaSpringBootIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID MISSING_APPLICATION_ID =
            UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";
    private static final Instant NOW = Instant.parse("2026-08-21T03:00:00Z");

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Test
    void findOwnedById_ShouldReturnApplication_WhenAllOwnershipValuesMatch() {
        LoanApplicationData stored = loanApplicationStore.insert(application());

        assertThat(loanApplicationStore.findOwnedById(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE)).contains(stored);
    }

    /**
     * Protects the anti-enumeration boundary for each mismatch partition.
     */
    @Test
    void findOwnedById_ShouldReturnEmpty_WhenAnyOwnershipValueDoesNotMatch() {
        loanApplicationStore.insert(application());

        assertThat(loanApplicationStore.findOwnedById(
                MISSING_APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE)).isEmpty();
        assertThat(loanApplicationStore.findOwnedById(
                APPLICATION_ID,
                "customer-user-999",
                CIF_CODE)).isEmpty();
        assertThat(loanApplicationStore.findOwnedById(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                "CIF999999")).isEmpty();
        assertThat(loanApplicationStore.findOwnedById(
                APPLICATION_ID,
                "customer-user-999",
                "CIF999999")).isEmpty();
    }

    private static LoanApplicationData application() {
        return new LoanApplicationData(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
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
                NOW,
                0,
                NOW,
                NOW,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-1",
                        LoanDocumentType.INCOME_PROOF,
                        NOW))
        );
    }
}
