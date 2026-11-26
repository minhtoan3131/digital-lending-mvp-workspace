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
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.CompleteDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.FailDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.OtpVerificationFailedException;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import com.digitalbank.lending.saga.loanapplication.api.StartDisbursementCommand;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the signing decision table with stateful fakes.
 *
 * <p>Call counts are asserted only where an absent OTP check or write is a
 * security or replay contract. Persisted fake state remains the main oracle.</p>
 */
class SignLoanContractServiceTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID MISSING_ID =
            UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final String OTHER_SUBJECT = "customer-user-999";
    private static final String OTHER_CIF = "CIF999999";
    private static final UUID CORRELATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";
    private static final String REQUESTED_CONTRACT_VERSION = "1.0";
    private static final String DIFFERENT_CONTRACT_VERSION = "1.1";
    private static final String VALID_OTP = "123456";
    private static final Instant CREATED_AT = Instant.parse("2026-08-22T03:00:00Z");
    private static final Instant SIGNED_AT = Instant.parse("2026-08-22T03:00:01Z");
    private static final Instant OTHER_SIGNED_AT = Instant.parse("2026-08-22T03:00:02Z");
    private static final Clock CLOCK = Clock.fixed(SIGNED_AT, ZoneOffset.UTC);

    @Test
    void sign_ShouldPersistSignature_WhenApplicationIsOwnedApprovedAndOtpIsValid() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(unsignedApproved(0));
        RecordingOtpVerificationPort otp = new RecordingOtpVerificationPort(true);
        SignLoanContractService service = service(store, otp);

        SignLoanContractResult result = service.sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP));

        LoanApplicationData stored = store.currentApplication();
        assertThat(result.contractSigned()).isTrue();
        assertThat(result.contractVersion()).isEqualTo(REQUESTED_CONTRACT_VERSION);
        assertThat(result.contractSignedAt()).isEqualTo(SIGNED_AT);
        assertThat(stored.contractSigned()).isTrue();
        assertThat(stored.contractSignedAt()).isEqualTo(SIGNED_AT);
        assertThat(stored.updatedAt()).isEqualTo(SIGNED_AT);
        assertThat(stored.version()).isEqualTo(1);
        assertThat(otp.verificationCount()).isEqualTo(1);
        assertThat(store.signatureUpdateCount()).isEqualTo(1);
    }

    @Test
    void sign_ShouldReplayPersistedResult_WhenSameContractVersionWasAlreadySigned() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(
                signed(REQUESTED_CONTRACT_VERSION, OTHER_SIGNED_AT, 4));
        RecordingOtpVerificationPort otp = new RecordingOtpVerificationPort(false);
        SignLoanContractService service = service(store, otp);

        SignLoanContractResult result = service.sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP));

        assertThat(result.contractSignedAt()).isEqualTo(OTHER_SIGNED_AT);
        assertThat(store.currentApplication().version()).isEqualTo(4);
        assertThat(otp.verificationCount()).isZero();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldAuditWithoutOtpOrWrite_WhenDifferentVersionWasAlreadySigned() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(
                signed(DIFFERENT_CONTRACT_VERSION, OTHER_SIGNED_AT, 4));
        RecordingOtpVerificationPort otp =
                new RecordingOtpVerificationPort(true);
        RecordingAuditUseCase audit = new RecordingAuditUseCase();

        assertThatThrownBy(() -> service(store, otp, audit).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                SecurityAuditReasonCode.CONTRACT_VERSION_CONFLICT,
                CUSTOMER_SUBJECT));
        assertThat(otp.verificationCount()).isZero();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldAuditWithoutOtpOrWrite_WhenApplicationIsNotApproved() {
        FakeLoanApplicationStore store =
                new FakeLoanApplicationStore(pending());
        RecordingOtpVerificationPort otp =
                new RecordingOtpVerificationPort(true);
        RecordingAuditUseCase audit = new RecordingAuditUseCase();

        assertThatThrownBy(() -> service(store, otp, audit).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                SecurityAuditReasonCode.APPLICATION_NOT_APPROVED,
                CUSTOMER_SUBJECT));
        assertThat(otp.verificationCount()).isZero();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldAuditAndReturnNeutralNotFound_WhenOwnershipDoesNotMatch() {
        FakeLoanApplicationStore store =
                new FakeLoanApplicationStore(unsignedApproved(0));
        RecordingOtpVerificationPort otp =
                new RecordingOtpVerificationPort(true);
        RecordingAuditUseCase audit = new RecordingAuditUseCase();

        assertThatThrownBy(() -> service(store, otp, audit).sign(command(
                APPLICATION_ID,
                OTHER_SUBJECT,
                OTHER_CIF,
                REQUESTED_CONTRACT_VERSION,
                VALID_OTP)))
                .isInstanceOf(LoanApplicationNotFoundException.class)
                .hasMessage("The requested resource was not found.");

        assertThat(audit.commands()).containsExactly(expectedAudit(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                OTHER_SUBJECT));
        assertThat(otp.verificationCount()).isZero();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldReturnNotFoundWithoutAudit_WhenApplicationIsMissing() {
        FakeLoanApplicationStore store =
                new FakeLoanApplicationStore(unsignedApproved(0));
        RecordingOtpVerificationPort otp =
                new RecordingOtpVerificationPort(true);
        RecordingAuditUseCase audit = new RecordingAuditUseCase();

        assertThatThrownBy(() -> service(store, otp, audit).sign(command(
                MISSING_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                REQUESTED_CONTRACT_VERSION,
                VALID_OTP)))
                .isInstanceOf(LoanApplicationNotFoundException.class);

        assertThat(audit.commands()).isEmpty();
        assertThat(otp.verificationCount()).isZero();
        assertThat(store.signatureUpdateCount()).isZero();
    }


    @Test
    void sign_ShouldRejectWithoutWrite_WhenOtpIsInvalid() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(unsignedApproved(0));
        RecordingOtpVerificationPort otp = new RecordingOtpVerificationPort(false);

        assertThatThrownBy(() -> service(store, otp).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(OtpVerificationFailedException.class)
                .hasMessage("The OTP could not be verified.")
                .hasMessageNotContaining(VALID_OTP);
        assertThat(store.currentApplication().contractSigned()).isFalse();
        assertThat(otp.verificationCount()).isEqualTo(1);
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldKeepStateUnchanged_WhenOtpVerificationIsUnavailable() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(unsignedApproved(0));
        ContractOtpVerificationPort unavailable = otpCode -> {
            throw new ContractOtpVerificationUnavailableException();
        };

        assertThatThrownBy(() -> service(store, unavailable).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(ContractOtpVerificationUnavailableException.class)
                .hasMessageNotContaining(VALID_OTP);
        assertThat(store.currentApplication().contractSigned()).isFalse();
        assertThat(store.signatureUpdateCount()).isZero();
    }

    @Test
    void sign_ShouldReplayWinner_WhenConcurrentRequestSignedSameVersion() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(unsignedApproved(0));
        store.rejectNextApplyWith(
                signed(REQUESTED_CONTRACT_VERSION, OTHER_SIGNED_AT, 1));
        RecordingOtpVerificationPort otp = new RecordingOtpVerificationPort(true);

        SignLoanContractResult result = service(store, otp).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP));

        assertThat(result.contractSignedAt()).isEqualTo(OTHER_SIGNED_AT);
        assertThat(store.currentApplication().version()).isEqualTo(1);
        assertThat(store.signatureUpdateCount()).isEqualTo(1);
    }

    @Test
    void sign_ShouldReportStateConflict_WhenConcurrentRequestSignedDifferentVersion() {
        FakeLoanApplicationStore store =
                new FakeLoanApplicationStore(unsignedApproved(0));
        store.rejectNextApplyWith(
                signed(DIFFERENT_CONTRACT_VERSION, OTHER_SIGNED_AT, 1));
        RecordingOtpVerificationPort otp =
                new RecordingOtpVerificationPort(true);
        RecordingAuditUseCase audit = new RecordingAuditUseCase();

        assertThatThrownBy(() -> service(store, otp, audit).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(ApplicationStateConflictException.class);

        assertThat(store.currentApplication().contractVersion())
                .isEqualTo(DIFFERENT_CONTRACT_VERSION);
        assertThat(audit.commands()).isEmpty();
    }


    @Test
    void sign_ShouldReportConcurrentConflict_WhenUnsignedApprovedVersionChanged() {
        FakeLoanApplicationStore store = new FakeLoanApplicationStore(unsignedApproved(0));
        store.rejectNextApplyWith(unsignedApproved(1));
        RecordingOtpVerificationPort otp = new RecordingOtpVerificationPort(true);

        assertThatThrownBy(() -> service(store, otp).sign(
                command(REQUESTED_CONTRACT_VERSION, VALID_OTP)))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class)
                .hasMessage("The application was updated by another request.");
        assertThat(store.currentApplication().contractSigned()).isFalse();
        assertThat(store.currentApplication().version()).isEqualTo(1);
    }

    private static SignLoanContractService service(
            FakeLoanApplicationStore store,
            ContractOtpVerificationPort otp) {
        return service(store, otp, new RecordingAuditUseCase());
    }

    private static SignLoanContractService service(
            FakeLoanApplicationStore store,
            ContractOtpVerificationPort otp,
            RecordSecurityAuditEventUseCase auditUseCase) {
        return new SignLoanContractService(
                store,
                otp,
                auditUseCase,
                new ContractSigningTransaction(store),
                CLOCK);
    }


    private static SignLoanContractCommand command(
            String contractVersion,
            String otpCode) {
        return command(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                contractVersion,
                otpCode);
    }

    private static SignLoanContractCommand command(
            UUID applicationId,
            String customerSubject,
            String cifCode,
            String contractVersion,
            String otpCode) {
        return new SignLoanContractCommand(
                applicationId,
                customerSubject,
                cifCode,
                CORRELATION_ID,
                contractVersion,
                otpCode);
    }

    private static LoanApplicationData unsignedApproved(long version) {
        return application(
                LoanApplicationStatus.APPROVED,
                false,
                null,
                null,
                version);
    }

    private static LoanApplicationData pending() {
        return application(
                LoanApplicationStatus.PENDING_EVALUATION,
                false,
                null,
                null,
                0);
    }

    private static LoanApplicationData signed(
            String contractVersion,
            Instant contractSignedAt,
            long version) {
        return application(
                LoanApplicationStatus.APPROVED,
                true,
                contractVersion,
                contractSignedAt,
                version);
    }

    private static LoanApplicationData application(
            LoanApplicationStatus status,
            boolean contractSigned,
            String contractVersion,
            Instant contractSignedAt,
            long version) {
        Long approvedAmount = status == LoanApplicationStatus.APPROVED
                ? 50_000_000L
                : null;
        Instant updatedAt = contractSignedAt == null ? CREATED_AT : contractSignedAt;

        return new LoanApplicationData(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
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
                CREATED_AT,
                version,
                CREATED_AT,
                updatedAt,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-1",
                        LoanDocumentType.INCOME_PROOF,
                        CREATED_AT)));
    }

    /**
     * Records only whether verification happened. It never stores the request OTP.
     */
    private static final class RecordingOtpVerificationPort
            implements ContractOtpVerificationPort {

        private final boolean accepted;
        private int verificationCount;

        private RecordingOtpVerificationPort(boolean accepted) {
            this.accepted = accepted;
        }

        @Override
        public boolean verify(String otpCode) {
            verificationCount++;
            return accepted;
        }

        int verificationCount() {
            return verificationCount;
        }
    }

    /**
     * Simulates successful updates and deterministic race outcomes in memory.
     */
    private static final class FakeLoanApplicationStore implements LoanApplicationStore {

        private LoanApplicationData current;
        private LoanApplicationData stateAfterRejectedApply;
        private int signatureUpdateCount;

        private FakeLoanApplicationStore(LoanApplicationData current) {
            this.current = current;
        }

        void rejectNextApplyWith(LoanApplicationData durableState) {
            stateAfterRejectedApply = durableState;
        }

        LoanApplicationData currentApplication() {
            return current;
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
            if (current == null
                    || !current.loanApplicationId().equals(loanApplicationId)) {
                return Optional.empty();
            }
            return Optional.of(current);
        }

        @Override
        public Optional<LoanApplicationData> findOwnedById(
                UUID loanApplicationId,
                String customerSubject,
                String cifCode) {
            if (current == null) {
                return Optional.empty();
            }
            boolean matches = current.loanApplicationId().equals(loanApplicationId)
                    && current.customerSubject().equals(customerSubject)
                    && current.cifCode().equals(cifCode);
            return matches ? Optional.of(current) : Optional.empty();
        }

        @Override
        public long count() {
            return current == null ? 0 : 1;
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
            if (stateAfterRejectedApply != null) {
                current = stateAfterRejectedApply;
                stateAfterRejectedApply = null;
                return false;
            }

            current = new LoanApplicationData(
                    current.loanApplicationId(),
                    current.customerSubject(),
                    current.cifCode(),
                    current.productCode(),
                    current.requestedAmount(),
                    current.approvedAmount(),
                    current.currency(),
                    current.termMonths(),
                    current.loanPurpose(),
                    current.settlementAccountId(),
                    current.applicationStatus(),
                    true,
                    command.contractVersion(),
                    command.signedAt(),
                    current.submittedAt(),
                    current.version() + 1,
                    current.createdAt(),
                    command.signedAt(),
                    current.documents());
            return true;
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

    private static RecordSecurityAuditEventCommand expectedAudit(
            SecurityAuditEventType eventType,
            SecurityAuditReasonCode reasonCode,
            String principalId) {
        return new RecordSecurityAuditEventCommand(
                eventType,
                SecurityAuditPrincipalType.CUSTOMER,
                principalId,
                SecurityAuditAction.SIGN_CONTRACT,
                SecurityAuditResourceType.LOAN_APPLICATION,
                APPLICATION_ID,
                SecurityAuditOutcome.REJECTED,
                reasonCode,
                CORRELATION_ID);
    }

    /**
     * Records audit commands so service tests can assert exact classification.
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
