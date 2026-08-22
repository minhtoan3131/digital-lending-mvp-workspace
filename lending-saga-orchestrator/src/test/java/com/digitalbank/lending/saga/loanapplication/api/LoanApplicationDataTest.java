package com.digitalbank.lending.saga.loanapplication.api;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests protecting the canonical invariants of {@link LoanApplicationData}.
 *
 * <p>These tests execute as pure Java unit tests without Spring context or database
 * dependencies, ensuring instant feedback on domain contract violations. PostgreSQL
 * integration tests separately verify that persistence constraints mirror these rules.</p>
 */
class LoanApplicationDataTest {

    private static final Instant NOW = Instant.parse("2026-08-21T03:00:00Z");

    /**
     * Verifies that an application is rejected when the supporting documents list is empty.
     */
    @Test
    void constructor_ShouldRejectApplication_WhenDocumentsAreEmpty() {
        assertThatThrownBy(() -> application(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("documents must contain between 1 and 5 items");
    }

    /**
     * Verifies that an application is rejected when the supporting documents list exceeds 5 items.
     */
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

    /**
     * Verifies that duplicate document identifiers within the application payload are rejected.
     */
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

    /**
     * Verifies that valid contract versions conforming to the numeric-dot-numeric format
     * and within the 16-character boundary are accepted for signed applications.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1.0", "12.34", "12345678.1234567"})
    void constructor_ShouldAcceptSignedApplication_WhenContractVersionIsValid(
            String contractVersion) {
        assertThatCode(() -> signedApplication(contractVersion, NOW.plusSeconds(1)))
                .doesNotThrowAnyException();
    }

    /**
     * Verifies that malformed contract version formats are rejected.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1", "v1.0", "1.0.0", ".1", "1."})
    void constructor_ShouldRejectSignedApplication_WhenContractVersionFormatIsInvalid(
            String contractVersion) {
        assertThatThrownBy(() -> signedApplication(contractVersion, NOW.plusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractVersion has an invalid format");
    }

    /**
     * Verifies that contract versions containing leading or trailing whitespace are rejected.
     */
    @ParameterizedTest
    @ValueSource(strings = {" 1.0", "1.0 "})
    void constructor_ShouldRejectSignedApplication_WhenContractVersionIsNotTrimmed(
            String contractVersion) {
        assertThatThrownBy(() -> signedApplication(contractVersion, NOW.plusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractVersion must be trimmed");
    }

    /**
     * Verifies that contract versions exceeding the 16-character limit are rejected.
     */
    @Test
    void constructor_ShouldRejectSignedApplication_WhenContractVersionIsLongerThanSixteen() {
        assertThatThrownBy(() -> signedApplication(
                "12345678.12345678",
                NOW.plusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractVersion must not be longer than 16 characters");
    }

    /**
     * Verifies that signed applications must not have a null or blank contract version.
     */
    @Test
    void constructor_ShouldRejectSignedApplication_WhenContractVersionIsMissing() {
        assertThatThrownBy(() -> signedApplication(null, NOW.plusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractVersion must not be blank");
    }

    /**
     * Verifies that signed applications must record a valid signing timestamp.
     */
    @Test
    void constructor_ShouldRejectSignedApplication_WhenSignedTimeIsMissing() {
        assertThatThrownBy(() -> signedApplication("1.0", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("contractSignedAt must not be null");
    }

    /**
     * Verifies that unsigned applications cannot hold contract version or signing timestamp details.
     */
    @Test
    void constructor_ShouldRejectUnsignedApplication_WhenContractDetailsExist() {
        assertThatThrownBy(() -> application(
                LoanApplicationStatus.PENDING_EVALUATION,
                null,
                false,
                "1.0",
                NOW.plusSeconds(1),
                List.of(document("DMS-OBJ-1"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsigned application must not have contract details");
    }

    private static LoanApplicationData signedApplication(
            String contractVersion,
            Instant contractSignedAt) {
        return application(
                LoanApplicationStatus.APPROVED,
                50_000_000L,
                true,
                contractVersion,
                contractSignedAt,
                List.of(document("DMS-OBJ-1"))
        );
    }

    private static LoanApplicationData application(List<LoanDocumentReferenceData> documents) {
        return application(
                LoanApplicationStatus.PENDING_EVALUATION,
                null,
                false,
                null,
                null,
                documents
        );
    }

    private static LoanApplicationData application(
            LoanApplicationStatus status,
            Long approvedAmount,
            boolean contractSigned,
            String contractVersion,
            Instant contractSignedAt,
            List<LoanDocumentReferenceData> documents) {
        return new LoanApplicationData(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                approvedAmount,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                contractSigned,
                contractVersion,
                contractSignedAt,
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

