package com.digitalbank.lending.saga.underwriting.application.service;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.*;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecutionStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies that a terminal underwriting decision is atomic across the loan
 * application and underwriting execution tables.
 */
class UnderwritingTerminalTransactionIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private UnderwritingExecutionStore executionStore;

    @Autowired
    private ClaimUnderwritingExecutionUseCase claimUseCase;

    @Autowired
    private UnderwritingExecutionTransaction transaction;

    @AfterEach
    void removeCompletionFailureTrigger() {
        jdbcTemplate.execute("""
            DROP TRIGGER IF EXISTS tr_test_fail_underwriting_completion
            ON underwriting_execution
            """);

        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS fail_underwriting_completion_test()");
    }


    /**
     * Verifies that an execution completion failure rolls back the application decision.
     */
    @Test
    void complete_ShouldRollbackApplication_WhenExecutionCompletionFails() {
        SubmitApplicationResult submitted = submitApplicationUseCase.submit(command());
        UUID applicationId = submitted.acceptance().loanApplicationId();

        LoanApplicationData pending =
                loanApplicationStore.findById(applicationId).orElseThrow();

        UnderwritingExecution ready =
                executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        Instant claimedAt = ready.updatedAt().plusSeconds(1);

        UnderwritingExecution claimed =
                claimUseCase.claimNext(
                                new ClaimUnderwritingExecutionCommand(
                                        "terminal-transaction-test-worker",
                                        claimedAt,
                                        Duration.ofSeconds(15),
                                        3))
                        .orElseThrow();

        installCompletionFailureTrigger();

        assertThatThrownBy(() -> transaction.complete(
                pending,
                claimed,
                LoanApplicationStatus.REJECTED,
                null,
                "AML_REJECT",
                claimedAt.plusSeconds(1)))
                .isInstanceOf(DataIntegrityViolationException.class);

        LoanApplicationData storedApplication =
                loanApplicationStore.findById(applicationId).orElseThrow();

        UnderwritingExecution storedExecution =
                executionStore.findByLoanApplicationId(applicationId).orElseThrow();

        assertThat(storedApplication.applicationStatus())
                .isEqualTo(LoanApplicationStatus.PENDING_EVALUATION);

        assertThat(storedApplication.approvedAmount()).isNull();

        assertThat(storedExecution.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.PROCESSING);

        assertThat(storedExecution.leaseOwner())
                .isEqualTo("terminal-transaction-test-worker");
    }

    private void installCompletionFailureTrigger() {
        jdbcTemplate.execute("""
            DROP TRIGGER IF EXISTS tr_test_fail_underwriting_completion
            ON underwriting_execution
            """);

        jdbcTemplate.execute("""
            CREATE OR REPLACE FUNCTION fail_underwriting_completion_test()
            RETURNS trigger AS $function$
            BEGIN
                IF NEW.execution_status = 'COMPLETED' THEN
                    RAISE EXCEPTION USING
                        ERRCODE = '23514',
                        MESSAGE = 'Injected completion failure';
                END IF;

                RETURN NEW;
            END;
            $function$ LANGUAGE plpgsql
            """);

        jdbcTemplate.execute("""
            CREATE TRIGGER tr_test_fail_underwriting_completion
            BEFORE UPDATE ON underwriting_execution
            FOR EACH ROW
            EXECUTE FUNCTION fail_underwriting_completion_test()
            """);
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



}
