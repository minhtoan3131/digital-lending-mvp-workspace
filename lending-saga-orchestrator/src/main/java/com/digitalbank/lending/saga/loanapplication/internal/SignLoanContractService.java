package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationPort;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.OtpVerificationFailedException;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Coordinates contract signing without holding a transaction during OTP verification.
 *
 * <p>Ownership, replay, and application state are checked before the OTP.
 * This order avoids unnecessary verification and protects application existence.</p>
 */
@Component
final class SignLoanContractService implements SignLoanContractUseCase {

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

    @Override
    public SignLoanContractResult sign(SignLoanContractCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }

        LoanApplicationData application = loanApplicationStore.findOwnedById(
                        command.loanApplicationId(),
                        command.customerSubject(),
                        command.cifCode())
                .orElseThrow(LoanApplicationNotFoundException::new);

        if (application.contractSigned()) {
            if (application.contractVersion().equals(command.contractVersion())) {
                return SignLoanContractResult.from(application);
            }
            throw new ApplicationStateConflictException();
        }

        if (application.applicationStatus() != LoanApplicationStatus.APPROVED) {
            throw new ApplicationStateConflictException();
        }

        // Keep OTP verification outside the short database write transaction.
        if (!otpVerificationPort.verify(command.otpCode())) {
            throw new OtpVerificationFailedException();
        }

        Instant signedAt = clock.instant();
        ApplyContractSignatureCommand persistenceCommand = new ApplyContractSignatureCommand(
                command.loanApplicationId(),
                command.customerSubject(),
                command.cifCode(),
                application.version(),
                command.contractVersion(),
                signedAt);
        return transaction.sign(application, persistenceCommand);
    }
}
