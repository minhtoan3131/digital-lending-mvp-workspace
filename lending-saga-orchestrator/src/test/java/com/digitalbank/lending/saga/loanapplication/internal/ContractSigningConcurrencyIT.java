package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Exercises service-level races against real PostgreSQL transactions.
 *
 * <p>Both requests read the unsigned row before the OTP barrier releases them.
 * Futures are joined before inspecting durable state. The test never assumes
 * which thread wins and never wraps the requests in a test transaction.</p>
 */
class ContractSigningConcurrencyIT extends AbstractContractSigningIT {

    @Test
    void sign_ShouldReturnOneDurableSignature_WhenSameVersionRequestsRace() throws Exception {
        LoanApplicationData before = seedApproved();
        List<Attempt> outcomes = race("1.0", "1.0");

        assertThat(outcomes).allSatisfy(outcome -> {
            assertThat(outcome.failure()).isNull();
            assertThat(outcome.result()).isNotNull();
        });
        assertThat(outcomes.get(0).result()).isEqualTo(outcomes.get(1).result());
        LoanApplicationData signed = reload();
        assertSignature(before, signed, outcomes.get(0).result());

        // Replaying after both commits must leave the complete durable row unchanged.
        var replay = signUseCase.sign(command("1.0"));
        assertThat(replay).isEqualTo(outcomes.get(0).result());
        assertThat(reload()).isEqualTo(signed);
        assertThat(auditCount()).isZero();
    }

    @Test
    void sign_ShouldKeepWinnerAndRejectOtherVersion_WhenDifferentVersionRequestsRace()
            throws Exception {
        LoanApplicationData before = seedApproved();
        List<Attempt> outcomes = race("1.0", "1.00");
        assertThat(outcomes).filteredOn(outcome -> outcome.result() != null).hasSize(1);
        assertThat(outcomes).filteredOn(outcome -> outcome.failure() == Failure.STATE_CONFLICT)
                .hasSize(1);
        Attempt winner = outcomes.stream().filter(outcome -> outcome.result() != null)
                .findFirst().orElseThrow();
        assertThat(winner.result().contractVersion()).isEqualTo(winner.requestedVersion());
        assertSignature(before, reload(), winner.result());
        assertThat(auditCount()).isZero();
    }

    /**
     * A change committed during OTP verification must not be overwritten by stale signing input.
     */
    @Test
    void sign_ShouldRejectStaleInput_WhenAnotherWriterChangesUnsignedApplication() {
        LoanApplicationData before = seedApproved();
        given(otpVerifier.verify(anyString())).willAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            int changed = jdbcTemplate.update("""
                    -- Simulate another committed writer, not a new production operation.
                    UPDATE loan_application
                    SET loan_purpose = ?, updated_at = ?, version = version + 1
                    WHERE id = ? AND version = ? AND contract_signed = FALSE
                    """, "Updated by another request", Timestamp.from(CREATED_AT.plusSeconds(1)),
                    APPLICATION_ID, before.version());
            assertThat(changed).isEqualTo(1);
            return true;
        });

        assertThatThrownBy(() -> signUseCase.sign(command("1.0")))
                .isInstanceOf(ConcurrentLoanApplicationUpdateException.class);
        LoanApplicationData after = reload();
        assertThat(after.version()).isEqualTo(before.version() + 1);
        assertThat(after.loanPurpose()).isEqualTo("Updated by another request");
        assertThat(after.contractSigned()).isFalse();
        assertThat(after.contractVersion()).isNull();
        assertThat(after.contractSignedAt()).isNull();
        assertThat(auditCount()).isZero();
    }

    @Test
    void update_ShouldChangeNoRows_WhenWriterUsesVersionBeforeSuccessfulSigning() {
        LoanApplicationData before = seedApproved();
        signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        int changed = jdbcTemplate.update("""
                -- The synthetic writer has the version it read before signing.
                UPDATE loan_application
                SET loan_purpose = ?, version = version + 1
                WHERE id = ? AND version = ?
                """, "Stale writer", APPLICATION_ID, before.version());
        assertThat(changed).isZero();
        assertThat(reload()).isEqualTo(signed);
    }

    /** Holds both requests after their initial read and bounds all coordination waits. */
    private List<Attempt> race(String firstVersion, String secondVersion) throws Exception {
        CyclicBarrier afterRead = new CyclicBarrier(2);
        given(otpVerifier.verify(anyString())).willAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            afterRead.await(5, TimeUnit.SECONDS);
            return true;
        });
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<Attempt> first = null;
        Future<Attempt> second = null;
        try {
            first = executor.submit(() -> attempt(firstVersion));
            second = executor.submit(() -> attempt(secondVersion));
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        } finally {
            // Do not let unfinished workers race with database cleanup in the next test.
            if (first != null && !first.isDone()) {
                first.cancel(true);
            }
            if (second != null && !second.isDone()) {
                second.cancel(true);
            }
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS))
                    .as("Signing workers must finish before database cleanup").isTrue();
        }
    }

    /** Keeps failures classified without returning a raw exception in diagnostic output. */
    private Attempt attempt(String version) {
        try {
            return new Attempt(version, signUseCase.sign(command(version)), null);
        } catch (ApplicationStateConflictException exception) {
            return new Attempt(version, null, Failure.STATE_CONFLICT);
        } catch (RuntimeException exception) {
            return new Attempt(version, null, Failure.UNEXPECTED);
        }
    }

    private static void assertSignature(
            LoanApplicationData before,
            LoanApplicationData after,
            SignLoanContractResult result) {
        assertThat(after.contractSigned()).isTrue();
        assertThat(after.contractVersion()).isEqualTo(result.contractVersion());
        assertThat(after.contractSignedAt()).isEqualTo(result.contractSignedAt());
        assertThat(after.updatedAt()).isEqualTo(result.contractSignedAt());
        assertThat(after.version()).isEqualTo(before.version() + 1);
        assertThat(after.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(after.requestedAmount()).isEqualTo(before.requestedAmount());
        assertThat(after.approvedAmount()).isEqualTo(before.approvedAmount());
        assertThat(after.customerSubject()).isEqualTo(before.customerSubject());
        assertThat(after.cifCode()).isEqualTo(before.cifCode());
        assertThat(after.productCode()).isEqualTo(before.productCode());
        assertThat(after.currency()).isEqualTo(before.currency());
        assertThat(after.termMonths()).isEqualTo(before.termMonths());
        assertThat(after.loanPurpose()).isEqualTo(before.loanPurpose());
        assertThat(after.settlementAccountId()).isEqualTo(before.settlementAccountId());
        assertThat(after.submittedAt()).isEqualTo(before.submittedAt());
        assertThat(after.createdAt()).isEqualTo(before.createdAt());
        assertThat(after.documents()).isEqualTo(before.documents());
    }

    private enum Failure {
        STATE_CONFLICT, UNEXPECTED
    }

    private record Attempt(
            String requestedVersion,
            SignLoanContractResult result,
            Failure failure) {
    }
}
