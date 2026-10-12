package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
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
 * Coordinates signing and records safe outcomes only after the write commits.
 *
 * <p>Callers must start outside a transaction. OTP verification occurs before
 * the separate short write transaction. Ownership, replay, and state checks
 * remain before OTP. No request data or raw exception is logged.</p>
 */
@Component
final class SignLoanContractService implements SignLoanContractUseCase {

    private static final Logger log = LoggerFactory.getLogger(SignLoanContractService.class);

    private final LoanApplicationStore loanApplicationStore;
    private final ContractOtpVerificationPort otpVerificationPort;
    private final ContractSigningTransaction transaction;
    private final Clock clock;

    SignLoanContractService(
            LoanApplicationStore loanApplicationStore,
            ContractOtpVerificationPort otpVerificationPort,
            ContractSigningTransaction transaction,
            Clock clock) {
        this.loanApplicationStore = loanApplicationStore;
        this.otpVerificationPort = otpVerificationPort;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Signs once or returns an existing exact-version signature.
     *
     * @param command validated trusted input whose OTP is transient
     * @return the persisted signature without replay metadata
     * @throws IllegalStateException when the caller has already opened a transaction
     */
    @Override
    public SignLoanContractResult sign(SignLoanContractCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Contract signing must start outside a transaction");
        }
        try {
            LoanApplicationData application = loanApplicationStore.findOwnedById(
                            command.loanApplicationId(),
                            command.customerSubject(), command.cifCode())
                    .orElseThrow(LoanApplicationNotFoundException::new);
            if (application.contractSigned()) {
                if (application.contractVersion().equals(command.contractVersion())) {
                    completed("REPLAY", command);
                    return SignLoanContractResult.from(application);
                }
                throw new ApplicationStateConflictException();
            }
            if (application.applicationStatus() != LoanApplicationStatus.APPROVED) {
                throw new ApplicationStateConflictException();
            }
            if (!otpVerificationPort.verify(command.otpCode())) {
                throw new OtpVerificationFailedException();
            }
            ApplyContractSignatureCommand persistenceCommand = new ApplyContractSignatureCommand(
                    command.loanApplicationId(), command.customerSubject(), command.cifCode(),
                    application.version(), command.contractVersion(), clock.instant());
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

    private static void completed(String outcome, SignLoanContractCommand command) {
        log.info("Application operation completed. operation=SIGN_CONTRACT "
                        + "outcome={} correlationId={}",
                outcome, command.correlationId());
    }

    private static void rejected(String outcome, SignLoanContractCommand command) {
        log.warn("Application operation failed. operation=SIGN_CONTRACT "
                        + "outcome={} correlationId={}",
                outcome, command.correlationId());
    }
}
