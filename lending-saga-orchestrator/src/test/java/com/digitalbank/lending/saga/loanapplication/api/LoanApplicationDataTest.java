package com.digitalbank.lending.saga.loanapplication.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects document cardinality and uniqueness before persistence.
 *
 * <p>These tests run without Spring because the rules belong to the
 * application-facing model. Database integration tests separately prove the
 * durable constraints.</p>
 */
class LoanApplicationDataTest {

    private static final Instant NOW = Instant.parse("2026-07-26T00:00:00Z");

    @Test
    void constructor_ShouldRejectApplication_WhenDocumentsAreEmpty() {
        assertThatThrownBy(() -> application(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("documents must contain between 1 and 5 items");
    }

    @Test
    void constructor_ShouldRejectApplication_WhenDocumentsContainSixItems() {
        ArrayList<LoanDocumentReferenceData> documents = new ArrayList<>();
        for (int index = 1; index <= 6; index++) {
            documents.add(document("DMS-OBJ-" + index));
        }

        assertThatThrownBy(() -> application(documents))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("documents must contain between 1 and 5 items");
    }

    @Test
    void constructor_ShouldRejectApplication_WhenDocumentIdIsDuplicated() {
        List<LoanDocumentReferenceData> documents = List.of(
                document("DMS-OBJ-duplicate"),
                document("DMS-OBJ-duplicate")
        );

        assertThatThrownBy(() -> application(documents))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("documentId must be unique");
    }

    private static LoanApplicationData application(
            List<LoanDocumentReferenceData> documents
    ) {
        return new LoanApplicationData(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                null,
                "VND",
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                LoanApplicationStatus.PENDING_EVALUATION,
                false,
                null,
                null,
                NOW,
                0,
                NOW,
                NOW,
                documents
        );
    }

    private static LoanDocumentReferenceData document(String documentId) {
        return new LoanDocumentReferenceData(
                documentId,
                LoanDocumentType.INCOME_PROOF,
                NOW
        );
    }
}
