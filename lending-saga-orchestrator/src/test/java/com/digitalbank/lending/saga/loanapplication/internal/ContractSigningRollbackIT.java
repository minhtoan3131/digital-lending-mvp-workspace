package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willAnswer;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Proves rollback at the real database update and post-update reload boundaries.
 * Test-only database objects are removed even when assertions fail.
 */
class ContractSigningRollbackIT extends AbstractContractSigningIT {

    @MockitoSpyBean
    LoanApplicationStore observedStore;

    @AfterEach
    void removeFailureObjects() {
        jdbcTemplate.execute(
                "DROP TRIGGER IF EXISTS tr_w6_fail_contract_update ON loan_application");
        jdbcTemplate.execute("DROP FUNCTION IF EXISTS w6_fail_contract_update()");
    }

    @Test
    void sign_ShouldLeaveOriginalRow_WhenDatabaseRejectsSignatureUpdate() {
        LoanApplicationData before = seedApproved();
        jdbcTemplate.execute("""
                -- This function exists only in the isolated Testcontainer database.
                CREATE FUNCTION w6_fail_contract_update() RETURNS trigger AS $body$
                BEGIN
                    RAISE EXCEPTION USING ERRCODE = '23514',
                        MESSAGE = 'Controlled contract update failure';
                END;
                $body$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER tr_w6_fail_contract_update
                AFTER UPDATE ON loan_application
                FOR EACH ROW WHEN (NEW.contract_signed = TRUE)
                EXECUTE FUNCTION w6_fail_contract_update()
                """);

        assertThatThrownBy(() -> signUseCase.sign(command("1.0")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(reload()).isEqualTo(before);
    }

    /** The second owned read is the reload inside the short signing transaction. */
    @Test
    void sign_ShouldRollbackWrittenSignature_WhenReloadFailsBeforeCommit() {
        LoanApplicationData before = seedApproved();
        AtomicInteger ownedReads = new AtomicInteger();
        willAnswer(invocation -> {
            if (ownedReads.incrementAndGet() == 2) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                Boolean written = jdbcTemplate.queryForObject(
                        "SELECT contract_signed FROM loan_application WHERE id = ?",
                        Boolean.class, APPLICATION_ID);
                assertThat(written).isTrue();
                throw new DataAccessResourceFailureException("Controlled contract reload failure");
            }
            return invocation.callRealMethod();
        }).given(observedStore).findOwnedById(eq(APPLICATION_ID), eq(SUBJECT), eq(CIF));

        assertThatThrownBy(() -> signUseCase.sign(command("1.0")))
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(reload()).isEqualTo(before);
    }
}
