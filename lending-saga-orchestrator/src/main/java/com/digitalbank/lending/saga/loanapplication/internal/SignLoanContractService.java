package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationOwnershipGuard;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.OtpVerificationFailedException;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Coordinates ownership, replay, state, OTP, and guarded contract signing.
 *
 * <p>Callers must start outside a transaction. Required ownership and
 * initial-state rejection audits commit before their classified exceptions
 * are thrown. OTP verification and the signature write run only after those
 * guards pass.</p>
 *
 * <p>Conflicts discovered after the write attempt are concurrency outcomes,
 * not initial state-guard violations, and do not create security audit events.</p>
 */
@Component
final class SignLoanContractService implements SignLoanContractUseCase {

    private static final Logger log =
            LoggerFactory.getLogger(SignLoanContractService.class);

    private final LoanApplicationStore loanApplicationStore;
    private final ContractOtpVerificationPort otpVerificationPort;
    private final RecordSecurityAuditEventUseCase auditUseCase;
    private final ContractSigningTransaction transaction;
    private final Clock clock;

    SignLoanContractService(
            LoanApplicationStore loanApplicationStore,
            ContractOtpVerificationPort otpVerificationPort,
            RecordSecurityAuditEventUseCase auditUseCase,
            ContractSigningTransaction transaction,
            Clock clock) {
        this.loanApplicationStore = loanApplicationStore;
        this.otpVerificationPort = otpVerificationPort;
        this.auditUseCase = auditUseCase;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Signs once or returns an existing exact-version signature.
     *
     * @param command validated trusted input whose OTP is transient
     * @return the persisted signature without replay metadata
     * @throws LoanApplicationNotFoundException when the row is missing or not owned
     * @throws ApplicationStateConflictException when the initial state rejects signing
     * @throws IllegalStateException when the caller has already opened a transaction
     */
    @Override
    public SignLoanContractResult sign(SignLoanContractCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Contract signing must start outside a transaction");
        }
        try {
            LoanApplicationData application = loanApplicationStore
                    .findById(command.loanApplicationId())
                    .orElseThrow(LoanApplicationNotFoundException::new);

            if (!LoanApplicationOwnershipGuard.isOwnedBy(
                    application,
                    command.customerSubject(),
                    command.cifCode())) {
                recordRejection(
                        command,
                        SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                        SecurityAuditReasonCode.OWNERSHIP_MISMATCH);
                throw new LoanApplicationNotFoundException();
            }

            if (application.contractSigned()) {
                if (application.contractVersion().equals(command.contractVersion())) {
                    completed("REPLAY", command);
                    return SignLoanContractResult.from(application);
                }
                recordRejection(
                        command,
                        SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                        SecurityAuditReasonCode.CONTRACT_VERSION_CONFLICT);
                throw new ApplicationStateConflictException();
            }

            if (application.applicationStatus() != LoanApplicationStatus.APPROVED) {
                recordRejection(
                        command,
                        SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                        SecurityAuditReasonCode.APPLICATION_NOT_APPROVED);
                throw new ApplicationStateConflictException();
            }

            if (!otpVerificationPort.verify(command.otpCode())) {
                throw new OtpVerificationFailedException();
            }

            ApplyContractSignatureCommand persistenceCommand =
                    new ApplyContractSignatureCommand(
                            command.loanApplicationId(),
                            command.customerSubject(),
                            command.cifCode(),
                            application.version(),
                            command.contractVersion(),
                            clock.instant());
            ContractSigningTransaction.Outcome outcome =
                    transaction.sign(application, persistenceCommand);

            // The Spring transaction has committed before this service receives the outcome.
            completed(outcome.replayed() ? "REPLAY" : "SUCCESS", command);
            return outcome.result();
        } catch (LoanApplicationNotFoundException exception) {
            rejected("NOT_FOUND", command);
            throw exception;
        } catch (ApplicationStateConflictException exception) {
            rejected("STATE_CONFLICT", command);
            throw exception;
        } catch (OtpVerificationFailedException exception) {
            rejected("OTP_FAILED", command);
            throw exception;
        } catch (ConcurrentLoanApplicationUpdateException exception) {
            rejected("CONCURRENT_CONFLICT", command);
            throw exception;
        } catch (ContractOtpVerificationUnavailableException exception) {
            rejected("UNAVAILABLE", command);
            throw exception;
        } catch (RuntimeException exception) {
            rejected("UNAVAILABLE", command);
            throw exception;
        }
    }

    /**
     * Commits one allowlisted rejection event before control returns to the branch.
     */
    private void recordRejection(
            SignLoanContractCommand command,
            SecurityAuditEventType eventType,
            SecurityAuditReasonCode reasonCode) {
        auditUseCase.record(new RecordSecurityAuditEventCommand(
                eventType,
                SecurityAuditPrincipalType.CUSTOMER,
                command.customerSubject(),
                SecurityAuditAction.SIGN_CONTRACT,
                SecurityAuditResourceType.LOAN_APPLICATION,
                command.loanApplicationId(),
                SecurityAuditOutcome.REJECTED,
                reasonCode,
                command.correlationId()));
    }

    private static void completed(
            String outcome,
            SignLoanContractCommand command) {
        log.info(
                "Application operation completed. operation=SIGN_CONTRACT "
                        + "outcome={} correlationId={}",
                outcome,
                command.correlationId());
    }

    private static void rejected(
            String outcome,
            SignLoanContractCommand command) {
        log.warn(
                "Application operation failed. operation=SIGN_CONTRACT "
                        + "outcome={} correlationId={}",
                outcome,
                command.correlationId());
    }
}
