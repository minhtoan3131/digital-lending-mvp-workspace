package com.digitalbank.lending.saga.loanapplication.internal;

import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.command;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.commandWithDocuments;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.document;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api
        .DuplicateLogicalIdempotencyRecordException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Proves atomic rollback for failures across the submit transaction.
 *
 * <p>Database triggers inject failures at exact PostgreSQL write boundaries.
 * They exist only during one test and are removed afterward. Snapshot failure
 * is injected through a spy that otherwise delegates to the real codec.</p>
 *
 * <p>The test methods run outside a test transaction. Database assertions
 * therefore observe the final result of the real production transaction.</p>
 */
class SubmitApplicationRollbackIT extends AbstractSagaSpringBootIT {

    private static final String FAILURE_FUNCTION = "fail_submit_test_write";
    private static final String IDEMPOTENCY_INSERT_TRIGGER =
            "tr_test_fail_idempotency_insert";
    private static final String APPLICATION_INSERT_TRIGGER =
            "tr_test_fail_application_insert";
    private static final String DOCUMENT_INSERT_TRIGGER =
            "tr_test_fail_document_insert";
    private static final String COMPLETION_UPDATE_TRIGGER =
            "tr_test_fail_completion_update";

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @MockitoSpyBean
    private SubmitApplicationSnapshotCodec snapshotCodec;

    @AfterEach
    void removeFailureObjects() {
        jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS tr_test_fail_idempotency_insert
                ON idempotency_record
                """);
        jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS tr_test_fail_application_insert
                ON loan_application
                """);
        jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS tr_test_fail_document_insert
                ON loan_document_reference
                """);
        jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS tr_test_fail_completion_update
                ON idempotency_record
                """);
        jdbcTemplate.execute(
                "DROP FUNCTION IF EXISTS " + FAILURE_FUNCTION + "()");
    }

    @Test
    void submit_ShouldCreateNoState_WhenIdempotencyInsertFails() {
        installFailureTrigger(
                IDEMPOTENCY_INSERT_TRIGGER,
                "BEFORE INSERT",
                "idempotency_record",
                "NEW.idempotency_key = '%s'::uuid".formatted(IDEMPOTENCY_KEY),
                "Injected idempotency insert failure");

        assertDatabaseFailure(() -> submitApplicationUseCase.submit(command()));

        assertNoSubmitState();
    }

    @Test
    void submit_ShouldRollbackProcessingRecord_WhenApplicationInsertFails() {
        installFailureTrigger(
                APPLICATION_INSERT_TRIGGER,
                "BEFORE INSERT",
                "loan_application",
                "NEW.requested_amount = 50000000",
                "Injected application insert failure");

        assertDatabaseFailure(() -> submitApplicationUseCase.submit(command()));

        assertNoSubmitState();
    }

    /**
     * Verifies rollback when a later document in the persistence graph fails.
     *
     * <p>Command validation sorts document IDs. The A document is inserted
     * before the Z document that activates the trigger.</p>
     */
    @Test
    void submit_ShouldRollbackApplicationAndEarlierDocument_WhenLaterDocumentFails() {
        installFailureTrigger(
                DOCUMENT_INSERT_TRIGGER,
                "BEFORE INSERT",
                "loan_document_reference",
                "NEW.document_id = 'DMS-OBJ-Z-FAIL'",
                "Injected document insert failure");

        assertDatabaseFailure(() -> submitApplicationUseCase.submit(
                commandWithDocuments(List.of(
                        document(
                                "DMS-OBJ-A-OK",
                                LoanDocumentType.INCOME_PROOF),
                        document(
                                "DMS-OBJ-Z-FAIL",
                                LoanDocumentType.OTHER_SUPPORTING_DOCUMENT)))));

        assertNoSubmitState();
    }

    @Test
    void submit_ShouldRollbackAllRows_WhenSnapshotEncodingFails() {
        willThrow(new IllegalStateException("Snapshot test failure"))
                .given(snapshotCodec)
                .encode(any());

        assertThatThrownBy(() -> submitApplicationUseCase.submit(command()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Snapshot test failure");

        assertNoSubmitState();
    }

    /**
     * Verifies rollback after application, documents, and snapshot are ready
     * but the PROCESSING-to-COMPLETED update cannot be flushed.
     */
    @Test
    void submit_ShouldRollbackAndAllowRetry_WhenCompletionFlushFails() {
        installFailureTrigger(
                COMPLETION_UPDATE_TRIGGER,
                "BEFORE UPDATE",
                "idempotency_record",
                """
                OLD.processing_status = 'PROCESSING'
                AND NEW.processing_status = 'COMPLETED'
                """,
                "Injected completion update failure");

        assertDatabaseFailure(() -> submitApplicationUseCase.submit(command()));
        assertNoSubmitState();

        // Removing the injected failure simulates a healthy retry. The same
        // key must be admitted as new because the failed transaction left no
        // durable PROCESSING or COMPLETED record.
        removeFailureObjects();

        SubmitApplicationResult retry =
                submitApplicationUseCase.submit(command());

        assertThat(retry.replayed()).isFalse();
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);
    }

    private void installFailureTrigger(
            String triggerName,
            String event,
            String table,
            String condition,
            String message) {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION fail_submit_test_write()
                RETURNS trigger AS $function$
                BEGIN
                    RAISE EXCEPTION USING
                        ERRCODE = '23514',
                        MESSAGE = TG_ARGV[0];
                END;
                $function$ LANGUAGE plpgsql
                """);

        // All identifiers and conditions come from private test constants.
        // Do not reuse this helper with external or user-provided input.
        jdbcTemplate.execute("""
                CREATE TRIGGER %s
                %s ON %s
                FOR EACH ROW
                WHEN (%s)
                EXECUTE FUNCTION fail_submit_test_write('%s')
                """.formatted(
                triggerName,
                event,
                table,
                condition,
                message));
    }

    private static void assertDatabaseFailure(ThrowingCallable action) {
        assertThatThrownBy(action)
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(
                        DuplicateLogicalIdempotencyRecordException.class);
    }

    /**
     * Verifies the transaction invariant across all three durable tables.
     */
    private void assertNoSubmitState() {
        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(documentCount()).isZero();
    }

    private int documentCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class);
        return count == null ? 0 : count;
    }
}

