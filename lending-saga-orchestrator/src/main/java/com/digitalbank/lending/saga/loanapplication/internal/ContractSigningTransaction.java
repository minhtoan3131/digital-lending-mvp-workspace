package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one guarded contract signature and classifies the durable result.
 *
 * <p>The transaction contains only the database update and one owned reload.
 * OTP verification and the initial business checks happen before this method.</p>
 */
@Component
class ContractSigningTransaction {

    private final LoanApplicationStore loanApplicationStore;

    ContractSigningTransaction(LoanApplicationStore loanApplicationStore) {
        this.loanApplicationStore = loanApplicationStore;
    }

    /**
     * Writes a contract signature using the version observed before OTP verification.
     *
     * <p>When the guarded update loses a race, the method reloads once and
     * classifies the persisted state. It never retries the write automatically.</p>
     *
     * @param expected application state read before OTP verification
     * @param command persistence command created after successful OTP verification;
     *                it intentionally contains no OTP
     * @return persisted first-sign or same-version race result
     */
    @Transactional
    public SignLoanContractResult sign(
            LoanApplicationData expected,
            ApplyContractSignatureCommand command) {
        if (expected == null || command == null) {
            throw new IllegalArgumentException("expected and command must not be null");
        }
        if (expected.version() != command.expectedVersion()) {
            throw new IllegalArgumentException(
                    "expected application version must match the persistence command");
        }

        boolean updated = loanApplicationStore.applyContractSignature(command);

        LoanApplicationData current = loanApplicationStore.findOwnedById(
                        command.loanApplicationId(),
                        command.customerSubject(),
                        command.cifCode())
                .orElseThrow(LoanApplicationNotFoundException::new);

        if (current.contractSigned()) {
            if (current.contractVersion().equals(command.contractVersion())) {
                return SignLoanContractResult.from(current);
            }
            throw new ApplicationStateConflictException();
        }

        if (current.applicationStatus() != LoanApplicationStatus.APPROVED) {
            throw new ApplicationStateConflictException();
        }

        if (!updated && current.version() != expected.version()) {
            throw new ConcurrentLoanApplicationUpdateException();
        }

        // A successful guarded update must reload as a complete signed tuple.
        // A rejected update with unchanged guards indicates an adapter contract defect.
        throw new IllegalStateException(
                "Contract signature update produced an inconsistent durable state");
    }
}
