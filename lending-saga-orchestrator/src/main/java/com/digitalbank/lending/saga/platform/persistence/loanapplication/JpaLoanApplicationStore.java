package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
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
    public long count() {
        return repository.count();
    }
}

