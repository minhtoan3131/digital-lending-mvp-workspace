package com.digitalbank.lending.saga.loanapplication.internal;

import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.out
        .UnderwritingExecutionStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Proves that intent insertion belongs to the existing submit transaction.
 * Tests transaction rollback consistency when underwriting intent insertion fails.
 */
class SubmitUnderwritingIntentRollbackIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Autowired
    private UnderwritingExecutionStore underwritingExecutionStore;

    @AfterEach
    void removeFailureObjects() {
        jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS tr_test_fail_underwriting_insert
                ON underwriting_execution
                """);
        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS fail_underwriting_intent_test_write()");
    }

    @Test
    void submit_ShouldRollbackAllState_WhenUnderwritingIntentInsertFails() {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION fail_underwriting_intent_test_write()
                RETURNS trigger AS $function$
                BEGIN
                    RAISE EXCEPTION USING
                        ERRCODE = '23514',
                        MESSAGE = 'Injected underwriting intent failure';
                END;
                $function$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER tr_test_fail_underwriting_insert
                BEFORE INSERT ON underwriting_execution
                FOR EACH ROW
                EXECUTE FUNCTION fail_underwriting_intent_test_write()
                """);

        assertThatThrownBy(() -> submitApplicationUseCase.submit(command()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(underwritingExecutionStore.count()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class)).isZero();
    }
}

