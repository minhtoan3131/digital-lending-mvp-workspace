package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.loanapplication.api.*;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores loan application data through JPA.
 *
 * <p>It maps between the application model and entities. It does not choose business defaults or
 * catch persistence conflicts.</p>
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
        int updated = repository.applyUnderwritingDecision(
                command.loanApplicationId(),
                command.expectedVersion(),
                LoanApplicationStatus.PENDING_EVALUATION,
                command.applicationStatus(),
                command.approvedAmount(),
                command.decidedAt());

        if (updated != 1) {
            throw new StaleLoanApplicationDecisionException();
        }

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

    @Override
    @Transactional
    public boolean startDisbursement(StartDisbursementCommand command) {
        int updated = repository.startDisbursement(
                command.loanApplicationId(),
                command.expectedVersion(),
                LoanApplicationStatus.APPROVED,
                LoanApplicationStatus.DISBURSING,
                command.startedAt()
        );
        return updated == 1;
    }

    @Override
    @Transactional
    public boolean failDisbursement(FailDisbursementCommand command) {
        int updated = repository.failDisbursement(
                command.loanApplicationId(),
                command.expectedVersion(),
                LoanApplicationStatus.DISBURSING,
                LoanApplicationStatus.DISBURSEMENT_FAILED,
                command.failedAt()
        );
        return updated == 1;
    }

    @Override
    @Transactional
    public boolean completeDisbursement(CompleteDisbursementCommand command) {
        int updated = repository.completeDisbursement(
                command.loanApplicationId(),
                command.expectedVersion(),
                LoanApplicationStatus.DISBURSING,
                LoanApplicationStatus.DISBURSED,
                command.completedAt()
        );
        return updated == 1;
    }

}

