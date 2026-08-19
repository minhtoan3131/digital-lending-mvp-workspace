package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.underwriting.application.port.in.ExecuteUnderwritingUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Executes one claimed underwriting step and applies the early-stop policy.
 *
 * <p>This service is intentionally not transactional. It calls an external
 * provider after the claim transaction has committed, then uses a short
 * transaction to checkpoint or finish the execution.</p>
 *
 * <p>Only safe provider outcomes and error codes are stored. Raw provider
 * responses are not part of the underwriting execution state.</p>
 */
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

    private static final Logger LOGGER = LoggerFactory.getLogger(UnderwritingOrchestrationService.class);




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



    /**
     * Executes the current provider step for one active claim.
     *
     * <p>A business result may checkpoint the next step or complete the
     * application. A provider operational failure is stored without changing
     * the pending application.</p>
     *
     * @param execution processing execution owned by the current worker
     * @throws StaleUnderwritingExecutionException when the claim is missing,
     *         completed, or no longer active
     */
    @Override
    public void execute(UnderwritingExecution execution) {

        requireActiveClaim(execution, Instant.now(clock));

        LoanApplicationData application = loanApplicationStore.findById(execution.loanApplicationId())
                                                                .orElse(null);

        if (application == null) {
            failOperationally(execution, APPLICATION_NOT_FOUND);
            return;
        }

        if (application.applicationStatus() != LoanApplicationStatus.PENDING_EVALUATION) {
            failOperationally(execution, APPLICATION_NOT_PENDING);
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
            failOperationally(execution, exception.errorCode().name());
        }

    }

    private void failOperationally(UnderwritingExecution execution, String errorCode) {
        transaction.failOperationally(execution, errorCode, Instant.now(clock));

        LOGGER.error(
                "Underwriting execution failed operationally. "
                        + "applicationId={}, executionId={}, step={}, outcome={}, "
                        + "correlationId={}, errorCode={}",
                execution.loanApplicationId(),
                execution.underwritingExecutionId(),
                execution.currentStep(),
                "OPERATIONAL_FAILURE",
                execution.correlationId(),
                errorCode);
    }


    private void checkpoint(UnderwritingExecution execution, String outcomeCategory) {
        transaction.checkpoint(execution, outcomeCategory, Instant.now(clock));

        LOGGER.info(
                "Underwriting step checkpointed. "
                        + "applicationId={}, executionId={}, step={}, outcome={}, correlationId={}",
                execution.loanApplicationId(),
                execution.underwritingExecutionId(),
                execution.currentStep(),
                outcomeCategory,
                execution.correlationId());
    }



    private void executeAml(
            LoanApplicationData application,
            UnderwritingExecution execution,
            UnderwritingProviderContext context) {
        AmlAssessment result = screenAmlPort.screen(context);

        switch (result) {
            case CLEAR ->
                    checkpoint(execution, "AML_CLEAR");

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
                    checkpoint(execution, "CIC_ACCEPTABLE");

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
                    checkpoint(execution, "EKYC_VERIFIED");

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
        // Reaching RULE proves that AML, CIC, and eKYC checkpoints completed.
        // The rule input therefore uses their canonical successful outcomes.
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


    /**
     * Atomically persists the terminal underwriting state and emits a structured completion trace log.
     *
     * <p>Enforces the persistence-first invariant: trace logging occurs strictly after the guarded database
     * transaction commits. Differentiates operational attention requirements by emitting WARN for MANUAL_REVIEW
     * and INFO for definitive business outcomes (APPROVED or REJECTED).</p>
     *
     * @param application the target loan application data record
     * @param execution the current underwriting execution tracking entity
     * @param status the final canonical status to assign to the loan application
     * @param approvedAmount the canonical approved credit amount, or null for non-approved states
     * @param outcomeCategory the canonical assessment outcome category of the terminal step
     */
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

        if (status == LoanApplicationStatus.MANUAL_REVIEW) {
            LOGGER.warn(
                    "Underwriting execution completed for manual review. "
                            + "applicationId={}, executionId={}, step={}, outcome={}, "
                            + "correlationId={}, finalStatus={}",
                    execution.loanApplicationId(),
                    execution.underwritingExecutionId(),
                    execution.currentStep(),
                    outcomeCategory,
                    execution.correlationId(),
                    status);
            return;
        }

        LOGGER.info(
                "Underwriting execution completed. "
                        + "applicationId={}, executionId={}, step={}, outcome={}, "
                        + "correlationId={}, finalStatus={}",
                execution.loanApplicationId(),
                execution.underwritingExecutionId(),
                execution.currentStep(),
                outcomeCategory,
                execution.correlationId(),
                status);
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
