package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.loanapplication.api.*;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores canonical loan application data through JPA.
 *
 * <p>The adapter converts between the application model and JPA entities. It
 * does not choose business defaults or catch persistence conflicts. Each
 * method joins an existing transaction or opens one when called alone.</p>
 */
@Component
class JpaLoanApplicationStore implements LoanApplicationStore {

    private final LoanApplicationJpaRepository repository;
    private final IdGenerator idGenerator;

    JpaLoanApplicationStore(
            LoanApplicationJpaRepository repository,
            IdGenerator idGenerator) {
        this.repository = repository;
        this.idGenerator = idGenerator;
    }

    @Override
    @Transactional
    public LoanApplicationData insert(LoanApplicationData application) {
        LoanApplicationEntity entity = LoanApplicationEntity.create(
                application,
                idGenerator
        );
        return repository.saveAndFlush(entity).toData();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LoanApplicationData> findById(UUID loanApplicationId) {
        return repository.findById(loanApplicationId)
                .map(LoanApplicationEntity::toData);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LoanApplicationData> findOwnedById(
            UUID loanApplicationId,
            String customerSubject,
            String cifCode) {
        return repository.findByIdAndCustomerSubjectAndCifCode(
                        loanApplicationId,
                        customerSubject,
                        cifCode)
                .map(LoanApplicationEntity::toData);
    }


    @Override
    @Transactional(readOnly = true)
    public long count() {
        return repository.count();
    }


    @Override
    @Transactional
    public LoanApplicationData applyUnderwritingDecision(
            ApplyUnderwritingDecisionCommand command) {
        // Step 1: Execute guarded update query in PostgreSQL
        int updated = repository.applyUnderwritingDecision(
                command.loanApplicationId(),
                command.expectedVersion(),
                LoanApplicationStatus.PENDING_EVALUATION,
                command.applicationStatus(),
                command.approvedAmount(),
                command.decidedAt());

        // Step 2: If 0 rows were updated, optimistic locking or status guard failed
        if (updated != 1) {
            throw new StaleLoanApplicationDecisionException();
        }

        // Step 3: Reload and return the newly updated domain data
        return repository.findById(command.loanApplicationId())
                .map(LoanApplicationEntity::toData)
                .orElseThrow(() -> new IllegalStateException(
                        "Updated loan application was not found"));
    }

    @Override
    @Transactional
    public boolean applyContractSignature(ApplyContractSignatureCommand command) {
        int updated = repository.applyContractSignature(
                command.loanApplicationId(),
                command.customerSubject(),
                command.cifCode(),
                LoanApplicationStatus.APPROVED,
                command.expectedVersion(),
                command.contractVersion(),
                command.signedAt()
        );
        return updated == 1;
    }

}

