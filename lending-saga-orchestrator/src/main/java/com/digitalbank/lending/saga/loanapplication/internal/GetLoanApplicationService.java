package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.*;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class GetLoanApplicationService implements GetLoanApplicationUseCase {
    private final LoanApplicationStore loanApplicationStore;

    GetLoanApplicationService(LoanApplicationStore loanApplicationStore) {
        this.loanApplicationStore = loanApplicationStore;
    }
    @Override
    public GetLoanApplicationResult get(GetLoanApplicationQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query must not be null");
        }

        LoanApplicationData application = loanApplicationStore.findOwnedById(query.loanApplicationId(), query.customerSubject(), query.cifCode())
                .orElseThrow(LoanApplicationNotFoundException::new);

        return new GetLoanApplicationResult(
                application.loanApplicationId(),
                application.productCode(),
                application.requestedAmount(),
                application.approvedAmount(),
                application.currency(),
                application.termMonths(),
                application.loanPurpose(),
                application.applicationStatus(),
                application.contractSigned(),
                application.submittedAt(),
                application.updatedAt(),
                null
        );
    }
}
