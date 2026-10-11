package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplyUnderwritingDecisionCommand;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects owned lookup and the public-safe read projection without Spring or a database.
 */
class GetLoanApplicationServiceTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";
    private static final Instant NOW = Instant.parse("2026-08-22T03:00:00Z");

    @Test
    void get_ShouldReturnPublicSafeResult_WhenApplicationIsOwned() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(application());
        GetLoanApplicationService service = new GetLoanApplicationService(store);

        GetLoanApplicationResult result = service.get(query());

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.productCode()).isEqualTo("CONSUMER_CASH_LOAN_V1");
        assertThat(result.requestedAmount()).isEqualTo(50_000_000L);
        assertThat(result.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.termMonths()).isEqualTo(24);
        assertThat(result.loanPurpose()).isEqualTo("Personal expenses");
        assertThat(result.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(result.contractSigned()).isFalse();
        assertThat(result.submittedAt()).isEqualTo(NOW);
        assertThat(result.updatedAt()).isEqualTo(NOW);
        assertThat(result.disbursementTransactionId()).isNull();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void get_ShouldReturnSameNotFoundFailure_WhenApplicationIsMissingOrNotOwned() {
        FakeLoanApplicationStore missingStore = new FakeLoanApplicationStore(null);
        FakeLoanApplicationStore wrongOwnerStore = new FakeLoanApplicationStore(application());
        wrongOwnerStore.hideOwnedApplication();

        assertThatThrownBy(() -> new GetLoanApplicationService(missingStore).get(query()))
                .isInstanceOf(LoanApplicationNotFoundException.class)
                .hasMessage("The requested resource was not found.");
        assertThatThrownBy(() -> new GetLoanApplicationService(wrongOwnerStore).get(query()))
                .isInstanceOf(LoanApplicationNotFoundException.class)
                .hasMessage("The requested resource was not found.");
    }

    @Test
    void query_ShouldRedactTrustedCustomerIdentity_FromToString() {
        String text = query().toString();

        assertThat(text)
                .contains("customerSubject=REDACTED", "cifCode=REDACTED")
                .doesNotContain(CUSTOMER_SUBJECT, CIF_CODE);
    }

    private static GetLoanApplicationQuery query() {
        return new GetLoanApplicationQuery(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                CORRELATION_ID);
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
                        NOW)));
    }

    /**
     * Provides only the store behavior needed by the read use case.
     */
    private static final class FakeLoanApplicationStore implements LoanApplicationStore {

        private final LoanApplicationData application;
        private boolean visibleToOwner = true;
        private int signatureUpdateCount;

        private FakeLoanApplicationStore(LoanApplicationData application) {
            this.application = application;
        }

        void hideOwnedApplication() {
            visibleToOwner = false;
        }

        int signatureUpdateCount() {
            return signatureUpdateCount;
        }

        @Override
        public LoanApplicationData insert(LoanApplicationData application) {
            throw new UnsupportedOperationException("insert is not used by this test");
        }

        @Override
        public Optional<LoanApplicationData> findById(UUID loanApplicationId) {
            return Optional.ofNullable(application);
        }

        @Override
        public Optional<LoanApplicationData> findOwnedById(
                UUID loanApplicationId,
                String customerSubject,
                String cifCode) {
            if (!visibleToOwner || application == null) {
                return Optional.empty();
            }
            boolean matches = application.loanApplicationId().equals(loanApplicationId)
                    && application.customerSubject().equals(customerSubject)
                    && application.cifCode().equals(cifCode);
            return matches ? Optional.of(application) : Optional.empty();
        }

        @Override
        public long count() {
            return application == null ? 0 : 1;
        }

        @Override
        public LoanApplicationData applyUnderwritingDecision(
                ApplyUnderwritingDecisionCommand command) {
            throw new UnsupportedOperationException(
                    "applyUnderwritingDecision is not used by this test");
        }

        @Override
        public boolean applyContractSignature(ApplyContractSignatureCommand command) {
            signatureUpdateCount++;
            throw new UnsupportedOperationException(
                    "applyContractSignature is not used by this test");
        }
    }
}
