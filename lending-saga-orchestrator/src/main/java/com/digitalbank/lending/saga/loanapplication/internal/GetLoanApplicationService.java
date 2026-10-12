package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the allowlisted owned application view without writing business state.
 *
 * <p>ID, subject, and CIF must match one stored application. A missing row and
 * an ownership mismatch share the same not-found outcome. Logs contain only
 * the operation, safe outcome, and trace ID, not ownership or response data.</p>
 */
@Component
public class GetLoanApplicationService implements GetLoanApplicationUseCase {

    private static final Logger log = LoggerFactory.getLogger(GetLoanApplicationService.class);

    private final LoanApplicationStore loanApplicationStore;

    GetLoanApplicationService(LoanApplicationStore loanApplicationStore) {
        this.loanApplicationStore = loanApplicationStore;
    }

    /**
     * Reads one application using validated trusted customer context.
     *
     * @param query canonical resource ID, trusted ownership values, and trace ID
     * @return the public allowlist projection without detailed contract fields
     * @throws LoanApplicationNotFoundException when no owned row matches
     */
    @Override
    public GetLoanApplicationResult get(GetLoanApplicationQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query must not be null");
        }
        try {
            LoanApplicationData application = loanApplicationStore.findOwnedById(
                            query.loanApplicationId(), query.customerSubject(), query.cifCode())
                    .orElseThrow(LoanApplicationNotFoundException::new);
            GetLoanApplicationResult result = new GetLoanApplicationResult(
                    application.loanApplicationId(), application.productCode(),
                    application.requestedAmount(), application.approvedAmount(),
                    application.currency(), application.termMonths(), application.loanPurpose(),
                    application.applicationStatus(), application.contractSigned(),
                    application.submittedAt(), application.updatedAt(), null);
            log.info("Application operation completed. operation=READ_APPLICATION outcome=SUCCESS "
                    + "correlationId={}", query.correlationId());
            return result;
        } catch (LoanApplicationNotFoundException exception) {
            log.warn("Application operation failed. operation=READ_APPLICATION outcome=NOT_FOUND "
                    + "correlationId={}", query.correlationId());
            throw exception;
        } catch (RuntimeException exception) {
            log.warn("Application operation failed. operation=READ_APPLICATION outcome=UNAVAILABLE "
                    + "correlationId={}", query.correlationId());
            throw exception;
        }
    }
}
