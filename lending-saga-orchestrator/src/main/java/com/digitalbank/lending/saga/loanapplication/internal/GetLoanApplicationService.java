package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationOwnershipGuard;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads the allowed view of an owned application without changing state.
 *
 * <p>A missing row and an ownership mismatch give the same not-found result. An ownership mismatch
 * first commits one security audit event. Logs never hold ownership values or response data.</p>
 */
@Component
public class GetLoanApplicationService implements GetLoanApplicationUseCase {

    private static final Logger log =
            LoggerFactory.getLogger(GetLoanApplicationService.class);

    private final LoanApplicationStore loanApplicationStore;
    private final RecordSecurityAuditEventUseCase auditUseCase;

    GetLoanApplicationService(
            LoanApplicationStore loanApplicationStore,
            RecordSecurityAuditEventUseCase auditUseCase) {
        this.loanApplicationStore = loanApplicationStore;
        this.auditUseCase = auditUseCase;
    }

    @Override
    public GetLoanApplicationResult get(GetLoanApplicationQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query must not be null");
        }
        try {
            LoanApplicationData application = loanApplicationStore
                    .findById(query.loanApplicationId())
                    .orElseThrow(LoanApplicationNotFoundException::new);

            if (!LoanApplicationOwnershipGuard.isOwnedBy(
                    application,
                    query.customerSubject(),
                    query.cifCode())) {
                recordOwnershipRejection(query);
                throw new LoanApplicationNotFoundException();
            }

            GetLoanApplicationResult result = new GetLoanApplicationResult(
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
                    null);
            log.info(
                    "Application operation completed. operation=READ_APPLICATION "
                            + "outcome=SUCCESS correlationId={}",
                    query.correlationId());
            return result;
        } catch (LoanApplicationNotFoundException exception) {
            log.warn(
                    "Application operation failed. operation=READ_APPLICATION "
                            + "outcome=NOT_FOUND correlationId={}",
                    query.correlationId());
            throw exception;
        } catch (RuntimeException exception) {
            log.warn(
                    "Application operation failed. operation=READ_APPLICATION "
                            + "outcome=UNAVAILABLE correlationId={}",
                    query.correlationId());
            throw exception;
        }
    }

    private void recordOwnershipRejection(GetLoanApplicationQuery query) {
        auditUseCase.record(new RecordSecurityAuditEventCommand(
                SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                SecurityAuditPrincipalType.CUSTOMER,
                query.customerSubject(),
                SecurityAuditAction.READ_APPLICATION,
                SecurityAuditResourceType.LOAN_APPLICATION,
                query.loanApplicationId(),
                SecurityAuditOutcome.REJECTED,
                SecurityAuditReasonCode.OWNERSHIP_MISMATCH,
                query.correlationId()));
    }
}
