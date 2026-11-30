package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplyUnderwritingDecisionCommand;
import com.digitalbank.lending.saga.loanapplication.api.CompleteDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.FailDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDisbursementReferenceReader;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.StartDisbursementCommand;
import java.time.Instant;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
    private static final UUID DISBURSEMENT_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Test
    void get_ShouldReturnPublicSafeResultWithoutAudit_WhenApplicationIsOwned() {
        FakeLoanApplicationStore store =
                new FakeLoanApplicationStore(application());
        RecordingAuditUseCase audit = new RecordingAuditUseCase();
        GetLoanApplicationService service =
                new GetLoanApplicationService(store, new FakeDisbursementReader(null), audit);

        GetLoanApplicationResult result = service.get(query(
                CUSTOMER_SUBJECT,
                CIF_CODE));

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.productCode()).isEqualTo("CONSUMER_CASH_LOAN_V1");
        assertThat(result.requestedAmount()).isEqualTo(50_000_000L);
        assertThat(result.approvedAmount()).isEqualTo(50_000_000L);
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.termMonths()).isEqualTo(24);
        assertThat(result.loanPurpose()).isEqualTo("Personal expenses");
        assertThat(result.applicationStatus())
                .isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(result.contractSigned()).isFalse();
        assertThat(result.submittedAt()).isEqualTo(NOW);
        assertThat(result.updatedAt()).isEqualTo(NOW);
        assertThat(result.disbursementTransactionId()).isNull();
        assertThat(store.signatureUpdateCount()).isZero();
        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void get_ShouldReturnNotFoundWithoutAudit_WhenApplicationIsMissing() {
        RecordingAuditUseCase audit = new RecordingAuditUseCase();
        GetLoanApplicationService service = new GetLoanApplicationService(
                new FakeLoanApplicationStore(null),
                new FakeDisbursementReader(null),
                audit);

        assertThatThrownBy(() -> service.get(query(
                CUSTOMER_SUBJECT,
                CIF_CODE)))
                .isInstanceOf(LoanApplicationNotFoundException.class)
                .hasMessage("The requested resource was not found.");

        assertThat(audit.commands()).isEmpty();
    }

    @Test
    void get_ShouldAuditThenReturnSameNotFound_WhenOwnershipDoesNotMatch() {
        RecordingAuditUseCase audit = new RecordingAuditUseCase();
        GetLoanApplicationService service = new GetLoanApplicationService(
                new FakeLoanApplicationStore(application()),
                new FakeDisbursementReader(DISBURSEMENT_ID),
                audit);

        assertThatThrownBy(() -> service.get(query(
                "customer-user-999",
                "CIF999999")))
                .isInstanceOf(LoanApplicationNotFoundException.class)
                .hasMessage("The requested resource was not found.");

        assertThat(audit.commands()).containsExactly(
                new RecordSecurityAuditEventCommand(
                        SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                        SecurityAuditPrincipalType.CUSTOMER,
                        "customer-user-999",
                        SecurityAuditAction.READ_APPLICATION,
                        SecurityAuditResourceType.LOAN_APPLICATION,
                        APPLICATION_ID,
                        SecurityAuditOutcome.REJECTED,
                        SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                        CORRELATION_ID));
    }


    /**
     * Protects the rule that the view shows the disbursement transaction ID once the customer has
     * confirmed a disbursement, for every disbursement state.
     */
    @ParameterizedTest
    @EnumSource(value = LoanApplicationStatus.class,
            names = {"DISBURSING", "DISBURSED", "DISBURSEMENT_FAILED"})
    void get_ShouldReturnDisbursementTransactionId_WhenCustomerConfirmedDisbursement(
            LoanApplicationStatus status) {
        FakeDisbursementReader reader = new FakeDisbursementReader(DISBURSEMENT_ID);
        GetLoanApplicationService service = new GetLoanApplicationService(
                new FakeLoanApplicationStore(application(status)),
                reader,
                new RecordingAuditUseCase());

        GetLoanApplicationResult result = service.get(query(CUSTOMER_SUBJECT, CIF_CODE));

        assertThat(result.applicationStatus()).isEqualTo(status);
        assertThat(result.disbursementTransactionId()).isEqualTo(DISBURSEMENT_ID);
        assertThat(reader.calls()).isEqualTo(1);
    }

    /**
     * Protects the read order: the status decides whether the ID is read. A disbursement that
     * commits after the status was read must not add an ID to an APPROVED view, because the BFF
     * would then reject the whole response.
     */
    @Test
    void get_ShouldNotReadDisbursementTransaction_WhenStatusIsBeforeDisbursement() {
        FakeDisbursementReader reader = new FakeDisbursementReader(DISBURSEMENT_ID);
        GetLoanApplicationService service = new GetLoanApplicationService(
                new FakeLoanApplicationStore(application()),
                reader,
                new RecordingAuditUseCase());

        GetLoanApplicationResult result = service.get(query(CUSTOMER_SUBJECT, CIF_CODE));

        assertThat(result.disbursementTransactionId()).isNull();
        assertThat(reader.calls()).isZero();
    }

    /**
     * Protects against hiding broken data: a disbursement status without a stored transaction
     * fails the read instead of returning a view with a missing ID.
     */
    @Test
    void get_ShouldFail_WhenDisbursementStatusHasNoTransaction() {
        GetLoanApplicationService service = new GetLoanApplicationService(
                new FakeLoanApplicationStore(application(LoanApplicationStatus.DISBURSED)),
                new FakeDisbursementReader(null),
                new RecordingAuditUseCase());

        assertThatThrownBy(() -> service.get(query(CUSTOMER_SUBJECT, CIF_CODE)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Disbursement transaction is missing for a disbursement status");
    }

    @Test
    void query_ShouldRedactTrustedCustomerIdentity_FromToString() {
        String text = query(CUSTOMER_SUBJECT, CIF_CODE).toString();

        assertThat(text)
                .contains("customerSubject=REDACTED", "cifCode=REDACTED")
                .doesNotContain(CUSTOMER_SUBJECT, CIF_CODE);
    }

    private static GetLoanApplicationQuery query(
            String customerSubject,
            String cifCode) {
        return new GetLoanApplicationQuery(
                APPLICATION_ID,
                customerSubject,
                cifCode,
                CORRELATION_ID);
    }

    private static LoanApplicationData application() {
        return application(LoanApplicationStatus.APPROVED);
    }

    private static LoanApplicationData application(LoanApplicationStatus status) {
        boolean signed = status.hasDisbursementTransaction();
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
                status,
                signed,
                signed ? "1.0" : null,
                signed ? NOW : null,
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
        private int signatureUpdateCount;

        private FakeLoanApplicationStore(LoanApplicationData application) {
            this.application = application;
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
            if (application == null
                    || !application.loanApplicationId().equals(loanApplicationId)) {
                return Optional.empty();
            }
            return Optional.of(application);
        }

        @Override
        public Optional<LoanApplicationData> findOwnedById(
                UUID loanApplicationId,
                String customerSubject,
                String cifCode) {
            if (application == null) {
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

        @Override
        public boolean startDisbursement(StartDisbursementCommand command) {
            throw new UnsupportedOperationException(
                    "startDisbursement is not used by this test");
        }

        @Override
        public boolean failDisbursement(FailDisbursementCommand command) {
            throw new UnsupportedOperationException(
                    "failDisbursement is not used by this test");
        }

        @Override
        public boolean completeDisbursement(CompleteDisbursementCommand command) {
            throw new UnsupportedOperationException(
                    "completeDisbursement is not used by this test");
        }
    }
    /**
     * Returns a fixed disbursement transaction ID and counts how often it is asked.
     */
    private static final class FakeDisbursementReader implements LoanDisbursementReferenceReader {

        private final UUID disbursementTransactionId;
        private int calls;

        private FakeDisbursementReader(UUID disbursementTransactionId) {
            this.disbursementTransactionId = disbursementTransactionId;
        }

        int calls() {
            return calls;
        }

        @Override
        public Optional<UUID> findDisbursementTransactionId(UUID loanApplicationId) {
            calls++;
            return Optional.ofNullable(disbursementTransactionId);
        }
    }

    /**
     * Records canonical audit commands without using Spring or a database.
     */
    private static final class RecordingAuditUseCase
            implements RecordSecurityAuditEventUseCase {

        private final List<RecordSecurityAuditEventCommand> commands =
                new ArrayList<>();

        @Override
        public void record(RecordSecurityAuditEventCommand command) {
            commands.add(command);
        }

        List<RecordSecurityAuditEventCommand> commands() {
            return List.copyOf(commands);
        }
    }

}
