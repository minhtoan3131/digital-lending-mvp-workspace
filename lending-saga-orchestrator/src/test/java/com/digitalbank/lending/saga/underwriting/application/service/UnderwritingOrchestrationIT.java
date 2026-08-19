package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.*;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.in.ExecuteUnderwritingUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies provider order, early-stop decisions, terminal state, and safe logs
 * through the real Saga persistence boundary.
 *
 * <p>The provider doubles also assert that external calls run outside a
 * database transaction.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
@Import(UnderwritingOrchestrationIT.ProviderTestConfiguration.class)
public class UnderwritingOrchestrationIT extends AbstractSagaSpringBootIT {

    @Autowired
    private ScenarioProviders providers;

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private UnderwritingExecutionStore executionStore;

    @Autowired
    private ClaimUnderwritingExecutionUseCase claimUseCase;

    @Autowired
    private ExecuteUnderwritingUseCase executeUseCase;

    @BeforeEach
    void resetProviders() {
        providers.calls.clear();
        providers.aml = AmlAssessment.CLEAR;
        providers.credit = CreditAssessment.ACCEPTABLE;
        providers.identity = IdentityAssessment.VERIFIED;
        providers.decision = UnderwritingDecision.approve(50_000_000L);
        providers.failOperationally = false;
    }

    /**
     * Verifies the complete four-step approval path and its sanitized completion log.
     */
    @Test
    void execute_ShouldApprove_WhenAllChecksPass(CapturedOutput output) {
        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.APPROVED,
                50_000_000L,
                "RULE_APPROVE");

        assertThat(providers.calls).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC,
                UnderwritingStep.RULE);

        UnderwritingExecution execution = executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        assertThat(output)
                .contains("Underwriting execution completed.")
                .contains("applicationId=" + applicationId)
                .contains("executionId=" + execution.underwritingExecutionId())
                .contains("step=RULE")
                .contains("outcome=RULE_APPROVE")
                .contains("correlationId=" + execution.correlationId())
                .contains("finalStatus=APPROVED")
                .doesNotContain("CIF000001", "customer-user-001", "Bearer ", "client_secret");


    }

    /**
     * Verifies that an AML rejection completes the application without later provider calls.
     */
    @Test
    void execute_ShouldRejectAndStop_WhenAmlRejects() {
        providers.aml = AmlAssessment.REJECT;

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.REJECTED,
                null,
                "AML_REJECT");

        assertThat(providers.calls).containsExactly(UnderwritingStep.AML);
    }

    /**
     * Verifies that uncertain AML data stops processing at manual review and
     * produces a safe warning.
     */
    @Test
    void execute_ShouldUseManualReviewAndStop_WhenAmlIsUncertain(CapturedOutput output) {
        providers.aml = AmlAssessment.UNCERTAIN;

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.MANUAL_REVIEW,
                null,
                "AML_UNCERTAIN");

        assertThat(providers.calls).containsExactly(UnderwritingStep.AML);
        UnderwritingExecution execution = executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        assertThat(output)
                .contains("WARN")
                .contains("Underwriting execution completed for manual review.")
                .contains("applicationId=" + applicationId)
                .contains("executionId=" + execution.underwritingExecutionId())
                .contains("step=AML")
                .contains("outcome=AML_UNCERTAIN")
                .contains("correlationId=" + execution.correlationId())
                .contains("finalStatus=MANUAL_REVIEW");


    }

    /**
     * Verifies that uncertain credit data stops processing before eKYC and Rule.
     */
    @Test
    void execute_ShouldUseManualReviewAndStop_WhenCicIsUncertain() {
        providers.credit = CreditAssessment.UNCERTAIN;

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.MANUAL_REVIEW,
                null,
                "CIC_UNCERTAIN");

        assertThat(providers.calls).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC);
    }

    /**
     * Verifies that uncertain identity data stops processing before Rule.
     */
    @Test
    void execute_ShouldUseManualReviewAndStop_WhenEkycIsUncertain() {
        providers.identity = IdentityAssessment.UNCERTAIN;

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.MANUAL_REVIEW,
                null,
                "EKYC_UNCERTAIN");

        assertThat(providers.calls).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC);
    }

    /**
     * Verifies that a Rule rejection completes the application after all required checks.
     */
    @Test
    void execute_ShouldReject_WhenRuleRejects() {
        providers.decision = UnderwritingDecision.reject();

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.REJECTED,
                null,
                "RULE_REJECT");

        assertThat(providers.calls).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC,
                UnderwritingStep.RULE);
    }

    /**
     * Verifies that a Rule manual-review decision is stored as a terminal business result.
     */
    @Test
    void execute_ShouldUseManualReview_WhenRuleRequestsReview() {
        providers.decision = UnderwritingDecision.manualReview();

        UUID applicationId = submitAndProcess();

        assertFinalState(
                applicationId,
                LoanApplicationStatus.MANUAL_REVIEW,
                null,
                "RULE_MANUAL_REVIEW");

        assertThat(providers.calls).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC,
                UnderwritingStep.RULE);
    }

    /**
     * Verifies that an operational provider failure does not create a business decision.
     */
    @Test
    void execute_ShouldKeepApplicationPending_WhenProviderOperationFails(CapturedOutput output) {
        providers.failOperationally = true;

        UUID applicationId = submitAndProcess();

        LoanApplicationData application = loanApplicationStore.findById(applicationId).orElseThrow();
        UnderwritingExecution execution =
                executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        assertThat(application.applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);
        assertThat(application.approvedAmount()).isNull();
        assertThat(execution.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.OPERATIONAL_FAILED);
        assertThat(execution.lastErrorCode()).isEqualTo("SERVICE_TOKEN_UNAVAILABLE");
        assertThat(providers.calls).containsExactly(UnderwritingStep.AML);
        assertThat(output)
                .contains("ERROR")
                .contains("Underwriting execution failed operationally.")
                .contains("applicationId=" + applicationId)
                .contains("executionId=" + execution.underwritingExecutionId())
                .contains("step=AML")
                .contains("outcome=OPERATIONAL_FAILURE")
                .contains("correlationId=" + execution.correlationId())
                .contains("errorCode=SERVICE_TOKEN_UNAVAILABLE")
                .doesNotContain("Injected safe test failure");
    }





    /**
     * Submits a loan application and synchronously drives the underwriting pipeline
     * to its terminal state without relying on background scheduler polling.
     *
     * <p>The loop executes up to four sequential iterations corresponding to the pipeline steps:
     * {@code AML -> CIC -> EKYC -> RULE}. In each iteration, it inspects the durable execution state,
     * acquires an active claim if the execution remains in {@code READY} status, and delegates processing
     * to {@code ExecuteUnderwritingUseCase}. The loop terminates early if a step produces a terminal decision.</p>
     *
     * @return the unique identifier of the newly submitted and processed loan application
     */
    private UUID submitAndProcess() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UUID applicationId = submitted.acceptance().loanApplicationId();

        for (int index = 0; index < 4; index++) {
            UnderwritingExecution current =
                    executionStore.findByLoanApplicationId(applicationId).orElseThrow();

            if (current.executionStatus() != UnderwritingExecutionStatus.READY) {
                break;
            }

            UnderwritingExecution claimed =
                    claimUseCase.claimNext(
                                    new ClaimUnderwritingExecutionCommand(
                                            "orchestration-test-worker",
                                            Instant.now(),
                                            Duration.ofSeconds(15),
                                            3))
                            .orElseThrow();

            executeUseCase.execute(claimed);
        }

        return applicationId;
    }

    /**
     * Asserts the final durable state of both the loan application and its underwriting execution
     * against the expected business outcome and database invariants.
     *
     * <p>Verifies the application status, approved monetary amount, terminal execution status,
     * terminal step advancement, persisted outcome category audit string, and ensures that the
     * execution lease was completely released.</p>
     *
     * @param applicationId   the unique identifier of the loan application to verify
     * @param expectedStatus  the expected final business status of the loan application
     * @param expectedAmount  the expected approved amount, or {@code null} if non-approved
     * @param expectedOutcome the expected classification outcome category persisted on the execution
     */
    private void assertFinalState(
            UUID applicationId,
            LoanApplicationStatus expectedStatus,
            Long expectedAmount,
            String expectedOutcome) {
        LoanApplicationData application = loanApplicationStore.findById(applicationId).orElseThrow();
        UnderwritingExecution execution =
                executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        assertThat(application.applicationStatus()).isEqualTo(expectedStatus);
        assertThat(application.approvedAmount()).isEqualTo(expectedAmount);
        assertThat(execution.executionStatus()).isEqualTo(UnderwritingExecutionStatus.COMPLETED);
        assertThat(execution.currentStep()).isEqualTo(UnderwritingStep.COMPLETED);
        assertThat(execution.lastOutcomeCategory()).isEqualTo(expectedOutcome);
        assertThat(execution.leaseOwner()).isNull();
    }



    private static SubmitApplicationCommand command() {
        return new SubmitApplicationCommand(
                "customer-user-001",
                "CIF000001",
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                List.of(new SubmitDocumentCommand(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanDocumentType.INCOME_PROOF)));
    }



    static final class ScenarioProviders
            implements ScreenAmlPort,
            LoadCreditAssessmentPort,
            VerifyIdentityPort,
            EvaluateUnderwritingRulePort {

        final List<UnderwritingStep> calls = new ArrayList<>();
        AmlAssessment aml = AmlAssessment.CLEAR;
        CreditAssessment credit = CreditAssessment.ACCEPTABLE;
        IdentityAssessment identity = IdentityAssessment.VERIFIED;
        UnderwritingDecision decision = UnderwritingDecision.approve(50_000_000L);
        boolean failOperationally;

        @Override
        public AmlAssessment screen(UnderwritingProviderContext context) {
            requireNoTransaction();
            calls.add(UnderwritingStep.AML);

            if (failOperationally) {
                throw new UnderwritingProviderOperationalException(
                        UnderwritingProviderErrorCode.SERVICE_TOKEN_UNAVAILABLE,
                        new IllegalStateException("Injected safe test failure"));
            }

            return aml;
        }

        @Override
        public CreditAssessment load(UnderwritingProviderContext context) {
            requireNoTransaction();
            calls.add(UnderwritingStep.CIC);
            return credit;
        }

        @Override
        public IdentityAssessment verify(UnderwritingProviderContext context) {
            requireNoTransaction();
            calls.add(UnderwritingStep.EKYC);
            return identity;
        }

        @Override
        public UnderwritingDecision evaluate(UnderwritingRuleFacts facts) {
            requireNoTransaction();
            calls.add(UnderwritingStep.RULE);
            return decision;
        }

        private static void requireNoTransaction() {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError(
                        "Provider call must run outside a database transaction");
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProviderTestConfiguration {

        @Bean
        @Primary
        ScenarioProviders scenarioProviders() {
            return new ScenarioProviders();
        }
    }


}
