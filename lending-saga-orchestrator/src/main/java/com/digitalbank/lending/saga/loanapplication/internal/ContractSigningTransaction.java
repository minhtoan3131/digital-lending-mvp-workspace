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
 * Applies one guarded signature and classifies its durable result.
 *
 * <p>The transaction contains only the database update and one owned reload.
 * The caller must use the Spring-managed bean so the method commits before
 * returning to the orchestration service. No success log is written here.</p>
 */
@Component
class ContractSigningTransaction {

    private final LoanApplicationStore loanApplicationStore;

    ContractSigningTransaction(LoanApplicationStore loanApplicationStore) {
        this.loanApplicationStore = loanApplicationStore;
    }

    /**
     * Writes once using the version observed before OTP verification.
     *
     * <p>A losing update reloads once and either returns the matching signature
     * or rejects the new durable state. The method never retries the write.</p>
     *
     * @param expected application state read before OTP verification
     * @param command guarded persistence input containing no OTP
     * @return internal result and replay classification; the public API uses only result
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

    /** Internal-only metadata; it must not be serialized as a public response. */
    record Outcome(SignLoanContractResult result, boolean replayed) {
    }
}
