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
 * Applies one guarded signature and classifies its result.
 *
 * <p>It holds only the database update and one reload. Call it through the Spring bean so it
 * commits before returning to the service.</p>
 */
@Component
class ContractSigningTransaction {

    private final LoanApplicationStore loanApplicationStore;

    ContractSigningTransaction(LoanApplicationStore loanApplicationStore) {
        this.loanApplicationStore = loanApplicationStore;
    }

    /**
     * Writes once using the version read before OTP verification.
     *
     * <p>If the update loses, it reloads once and returns the matching signature or rejects the new
     * state. It never retries the write.</p>
     */
    @Transactional
    public Outcome sign(LoanApplicationData expected, ApplyContractSignatureCommand command) {
        if (expected == null || command == null) {
            throw new IllegalArgumentException("expected and command must not be null");
        }
        if (expected.version() != command.expectedVersion()) {
            throw new IllegalArgumentException(
                    "expected application version must match the persistence command");
        }
        boolean updated = loanApplicationStore.applyContractSignature(command);
        LoanApplicationData current = loanApplicationStore.findOwnedById(
                        command.loanApplicationId(), command.customerSubject(), command.cifCode())
                .orElseThrow(LoanApplicationNotFoundException::new);

        if (current.contractSigned()) {
            if (current.contractVersion().equals(command.contractVersion())) {
                return new Outcome(SignLoanContractResult.from(current), !updated);
            }
            throw new ApplicationStateConflictException();
        }
        if (current.applicationStatus() != LoanApplicationStatus.APPROVED) {
            throw new ApplicationStateConflictException();
        }
        if (!updated && current.version() != expected.version()) {
            throw new ConcurrentLoanApplicationUpdateException();
        }
        throw new IllegalStateException(
                "Contract signature update produced an inconsistent durable state");
    }

    record Outcome(SignLoanContractResult result, boolean replayed) {
    }
}
