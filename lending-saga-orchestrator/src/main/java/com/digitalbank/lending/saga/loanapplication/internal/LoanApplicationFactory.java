package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Creates the initial business state for an accepted submit command.
 *
 * <p>It owns the backend defaults. Callers cannot choose the ID, status, approved amount, currency
 * or contract state.</p>
 */
@Component
final class LoanApplicationFactory {

    private final IdGenerator idGenerator;

    LoanApplicationFactory(IdGenerator idGenerator) {
        this.idGenerator = idGenerator;
    }

    LoanApplicationData create(
            SubmitApplicationCommand command,
            Instant submittedAt) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        if (submittedAt == null) {
            throw new IllegalArgumentException("submittedAt must not be null");
        }

        List<LoanDocumentReferenceData> documents = command.documents().stream()
                .map(document -> new LoanDocumentReferenceData(
                        document.documentId(),
                        document.documentType(),
                        submittedAt
                ))
                .toList();

        return new LoanApplicationData(
                idGenerator.newId(),
                command.customerSubject(),
                command.cifCode(),
                command.productCode(),
                command.requestedAmount(),
                null,
                "VND",
                command.termMonths(),
                command.loanPurpose(),
                command.settlementAccountId(),
                LoanApplicationStatus.PENDING_EVALUATION,
                false,
                null,
                null,
                submittedAt,
                0,
                submittedAt,
                submittedAt,
                documents
        );
    }
}

