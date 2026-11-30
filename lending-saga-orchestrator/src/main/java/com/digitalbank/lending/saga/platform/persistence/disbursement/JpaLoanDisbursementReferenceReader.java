package com.digitalbank.lending.saga.platform.persistence.disbursement;

import com.digitalbank.lending.saga.loanapplication.api.LoanDisbursementReferenceReader;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the disbursement transaction ID for the loan application view.
 *
 * <p>It reads one column and never takes a lease or a row lock, so a customer read cannot slow
 * down or block the disbursement worker.</p>
 */
@Component
class JpaLoanDisbursementReferenceReader implements LoanDisbursementReferenceReader {

    private final DisbursementTransactionJpaRepository repository;

    JpaLoanDisbursementReferenceReader(DisbursementTransactionJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> findDisbursementTransactionId(UUID loanApplicationId) {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        return repository.findIdByLoanApplicationId(loanApplicationId);
    }
}
