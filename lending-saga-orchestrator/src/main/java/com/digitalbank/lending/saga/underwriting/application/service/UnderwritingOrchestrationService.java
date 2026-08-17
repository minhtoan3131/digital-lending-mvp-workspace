package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.underwriting.application.port.in.ExecuteUnderwritingUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.*;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

@Component
public final class UnderwritingOrchestrationService
        implements ExecuteUnderwritingUseCase {

    private final LoanApplicationStore loanApplicationStore;
    private final ScreenAmlPort screenAmlPort;
    private final LoadCreditAssessmentPort creditPort;
    private final VerifyIdentityPort identityPort;
    private final EvaluateUnderwritingRulePort rulePort;
    private final UnderwritingExecutionTransaction transaction;
    private final Clock clock;

    private static final String APPLICATION_NOT_FOUND = "LOAN_APPLICATION_NOT_FOUND";

    private static final String APPLICATION_NOT_PENDING = "LOAN_APPLICATION_NOT_PENDING";


    public UnderwritingOrchestrationService(
            LoanApplicationStore loanApplicationStore,
            ScreenAmlPort screenAmlPort,
            LoadCreditAssessmentPort creditPort,
            VerifyIdentityPort identityPort,
            EvaluateUnderwritingRulePort rulePort,
            UnderwritingExecutionTransaction transaction,
            Clock clock) {

        this.loanApplicationStore = loanApplicationStore;
        this.screenAmlPort = screenAmlPort;
        this.creditPort = creditPort;
        this.identityPort = identityPort;
        this.rulePort = rulePort;
        this.transaction = transaction;
        this.clock = clock;
    }



    @Override
    public void execute(UnderwritingExecution execution) {

        requireActiveClaim(execution, Instant.now(clock));

        LoanApplicationData application = loanApplicationStore.findById(execution.loanApplicationId())
                                                                .orElse(null);

        if (application == null) {
            transaction.failOperationally(execution, APPLICATION_NOT_FOUND, Instant.now(clock));
            return;
        }

        if (application.applicationStatus() != LoanApplicationStatus.PENDING_EVALUATION) {
            transaction.failOperationally(execution, APPLICATION_NOT_PENDING, Instant.now(clock));
            return;
        }

        UnderwritingProviderContext context =
                new UnderwritingProviderContext(
                        execution.underwritingExecutionId(),
                        application.loanApplicationId(),
                        execution.correlationId(),
                        application.cifCode());


        try {
            switch (execution.currentStep()) {
                case AML -> executeAml(application, execution, context);
                case CIC -> executeCic(application, execution, context);
                case EKYC -> executeEkyc(application, execution, context);
                case RULE -> executeRule(application, execution, context);
                case COMPLETED -> throw new StaleUnderwritingExecutionException();
            }
        } catch (UnderwritingProviderOperationalException exception) {
            transaction.failOperationally(
                    execution,
                    exception.errorCode().name(),
                    Instant.now(clock));
        }

    }

    private void executeAml(
            LoanApplicationData application,
            UnderwritingExecution execution,
            UnderwritingProviderContext context) {
        AmlAssessment result = screenAmlPort.screen(context);

        switch (result) {
            case CLEAR ->
                    transaction.checkpoint(execution, "AML_CLEAR", Instant.now(clock));

            case REJECT ->
                    complete(application, execution, LoanApplicationStatus.REJECTED, null, "AML_REJECT");

            case UNCERTAIN ->
                    complete(
                            application,
                            execution,
                            LoanApplicationStatus.MANUAL_REVIEW,
                            null,
                            "AML_UNCERTAIN");
        }
    }

    private void executeCic(
            LoanApplicationData application,
            UnderwritingExecution execution,
            UnderwritingProviderContext context) {
        CreditAssessment result = creditPort.load(context);

        switch (result) {
            case ACCEPTABLE ->
                    transaction.checkpoint(execution, "CIC_ACCEPTABLE", Instant.now(clock));

            case UNCERTAIN ->
                    complete(
                            application,
                            execution,
                            LoanApplicationStatus.MANUAL_REVIEW,
                            null,
                            "CIC_UNCERTAIN");
        }
    }

    private void executeEkyc(
            LoanApplicationData application,
            UnderwritingExecution execution,
            UnderwritingProviderContext context) {
        IdentityAssessment result = identityPort.verify(context);

        switch (result) {
            case VERIFIED ->
                    transaction.checkpoint(execution, "EKYC_VERIFIED", Instant.now(clock));

            case UNCERTAIN ->
                    complete(
                            application,
                            execution,
                            LoanApplicationStatus.MANUAL_REVIEW,
                            null,
                            "EKYC_UNCERTAIN");
        }
    }

    private void executeRule(
            LoanApplicationData application,
            UnderwritingExecution execution,
            UnderwritingProviderContext context) {
        UnderwritingRuleFacts facts = new UnderwritingRuleFacts(
                context,
                application.productCode(),
                application.requestedAmount(),
                application.currency(),
                application.termMonths(),
                AmlAssessment.CLEAR,
                CreditAssessment.ACCEPTABLE,
                IdentityAssessment.VERIFIED);

        UnderwritingDecision decision = rulePort.evaluate(facts);

        switch (decision.type()) {
            case APPROVE ->
                    complete(
                            application,
                            execution,
                            LoanApplicationStatus.APPROVED,
                            decision.approvedAmount(),
                            "RULE_APPROVE");

            case REJECT ->
                    complete(application, execution, LoanApplicationStatus.REJECTED, null, "RULE_REJECT");

            case MANUAL_REVIEW ->
                    complete(
                            application,
                            execution,
                            LoanApplicationStatus.MANUAL_REVIEW,
                            null,
                            "RULE_MANUAL_REVIEW");
        }
    }




    private void complete(
            LoanApplicationData application,
            UnderwritingExecution execution,
            LoanApplicationStatus status,
            Long approvedAmount,
            String outcomeCategory) {
        transaction.complete(
                application,
                execution,
                status,
                approvedAmount,
                outcomeCategory,
                Instant.now(clock));
    }




    private static void requireActiveClaim(UnderwritingExecution execution, Instant now) {
        if (execution == null
                || execution.executionStatus() != UnderwritingExecutionStatus.PROCESSING
                || execution.currentStep() == UnderwritingStep.COMPLETED
                || execution.leaseOwner() == null
                || execution.leaseUntil() == null
                || !execution.leaseUntil().isAfter(now)) {
            throw new StaleUnderwritingExecutionException();
        }
    }


}
