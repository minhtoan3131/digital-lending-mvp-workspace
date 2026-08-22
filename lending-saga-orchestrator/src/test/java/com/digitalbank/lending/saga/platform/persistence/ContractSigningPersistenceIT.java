package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.ApplyContractSignatureCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Integration tests verifying guarded contract signing persistence operations with PostgreSQL.
 *
 * <p>Validates exact post-conditions for successful signing, zero-row guard enforcement
 * across invalid states, direct database check constraint enforcement, and one-winner
 * concurrency behavior under race conditions. Test methods are intentionally non-transactional
 * to observe real database commit visibility.</p>
 */
@Timeout(20)
class ContractSigningPersistenceIT extends AbstractSagaSpringBootIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID PENDING_APPLICATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID MISSING_APPLICATION_ID =
            UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";
    private static final Instant CREATED_AT =
            Instant.parse("2026-08-21T03:00:00Z");
    private static final Instant FIRST_SIGNED_AT =
            Instant.parse("2026-08-21T03:00:01Z");
    private static final Instant SECOND_SIGNED_AT =
            Instant.parse("2026-08-21T03:00:02Z");

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    /**
     * Verifies that a valid signing command updates exact contract fields, increments
     * the optimistic version by 1, and preserves all immutable business fields.
     */
    @Test
    void applyContractSignature_ShouldUpdateExactFields_WhenAllGuardsMatch() {
        LoanApplicationData before = loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));

        boolean applied = loanApplicationStore.applyContractSignature(
                command("1.0", before.version(), FIRST_SIGNED_AT));
        LoanApplicationData after = loanApplicationStore.findOwnedById(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE).orElseThrow();

        assertThat(applied).isTrue();
        assertThat(after.contractSigned()).isTrue();
        assertThat(after.contractVersion()).isEqualTo("1.0");
        assertThat(after.contractSignedAt()).isEqualTo(FIRST_SIGNED_AT);
        assertThat(after.updatedAt()).isEqualTo(FIRST_SIGNED_AT);
        assertThat(after.version()).isEqualTo(before.version() + 1);

        assertThat(after.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(after.approvedAmount()).isEqualTo(before.approvedAmount());
        assertThat(after.requestedAmount()).isEqualTo(before.requestedAmount());
        assertThat(after.customerSubject()).isEqualTo(before.customerSubject());
        assertThat(after.cifCode()).isEqualTo(before.cifCode());
        assertThat(after.productCode()).isEqualTo(before.productCode());
        assertThat(after.settlementAccountId()).isEqualTo(before.settlementAccountId());
        assertThat(after.documents()).isEqualTo(before.documents());
        assertThat(after.createdAt()).isEqualTo(before.createdAt());
    }

    /**
     * Verifies that the guarded update returns false and modifies zero rows when any
     * predicate (ID, customerSubject, cifCode, optimistic version, or status) fails to match.
     */
    @Test
    void applyContractSignature_ShouldReturnFalse_WhenAnyGuardDoesNotMatch() {
        LoanApplicationData approved = loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));
        LoanApplicationData pending = loanApplicationStore.insert(
                application(PENDING_APPLICATION_ID, LoanApplicationStatus.PENDING_EVALUATION));

        assertThat(loanApplicationStore.applyContractSignature(
                new ApplyContractSignatureCommand(
                        MISSING_APPLICATION_ID,
                        CUSTOMER_SUBJECT,
                        CIF_CODE,
                        approved.version(),
                        "1.0",
                        FIRST_SIGNED_AT))).isFalse();
        assertThat(loanApplicationStore.applyContractSignature(
                new ApplyContractSignatureCommand(
                        APPLICATION_ID,
                        "customer-user-999",
                        CIF_CODE,
                        approved.version(),
                        "1.0",
                        FIRST_SIGNED_AT))).isFalse();
        assertThat(loanApplicationStore.applyContractSignature(
                new ApplyContractSignatureCommand(
                        APPLICATION_ID,
                        CUSTOMER_SUBJECT,
                        "CIF999999",
                        approved.version(),
                        "1.0",
                        FIRST_SIGNED_AT))).isFalse();
        assertThat(loanApplicationStore.applyContractSignature(
                command("1.0", approved.version() + 1, FIRST_SIGNED_AT))).isFalse();
        assertThat(loanApplicationStore.applyContractSignature(
                new ApplyContractSignatureCommand(
                        PENDING_APPLICATION_ID,
                        CUSTOMER_SUBJECT,
                        CIF_CODE,
                        pending.version(),
                        "1.0",
                        FIRST_SIGNED_AT))).isFalse();

        LoanApplicationData unchangedApproved = loanApplicationStore.findById(
                APPLICATION_ID).orElseThrow();
        LoanApplicationData unchangedPending = loanApplicationStore.findById(
                PENDING_APPLICATION_ID).orElseThrow();

        assertThat(unchangedApproved.contractSigned()).isFalse();
        assertThat(unchangedApproved.version()).isEqualTo(approved.version());
        assertThat(unchangedPending.contractSigned()).isFalse();
        assertThat(unchangedPending.version()).isEqualTo(pending.version());
    }

    /**
     * Verifies that signing an already-signed application returns false without overwriting
     * the existing contract version, timestamp, or incrementing the row version.
     */
    @Test
    void applyContractSignature_ShouldReturnFalseWithoutOverwrite_WhenAlreadySigned() {
        LoanApplicationData before = loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));
        assertThat(loanApplicationStore.applyContractSignature(
                command("1.0", before.version(), FIRST_SIGNED_AT))).isTrue();

        boolean secondApplied = loanApplicationStore.applyContractSignature(
                command("2.0", before.version() + 1, SECOND_SIGNED_AT));
        LoanApplicationData after = loanApplicationStore.findById(
                APPLICATION_ID).orElseThrow();

        assertThat(secondApplied).isFalse();
        assertThat(after.contractVersion()).isEqualTo("1.0");
        assertThat(after.contractSignedAt()).isEqualTo(FIRST_SIGNED_AT);
        assertThat(after.updatedAt()).isEqualTo(FIRST_SIGNED_AT);
        assertThat(after.version()).isEqualTo(before.version() + 1);
    }

    /**
     * Bypasses application validation layers using direct SQL to prove that PostgreSQL check
     * constraints independently reject malformed, untrimmed, or oversized contract versions.
     */
    @ParameterizedTest
    @ValueSource(strings = {"v1.0", "1", "1.0 ", "12345678.12345678"})
    void database_ShouldRejectSignedContract_WhenVersionIsInvalid(String contractVersion) {
        loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE loan_application
                SET contract_signed = TRUE,
                    contract_version = ?,
                    contract_signed_at = ?,
                    updated_at = ?
                WHERE id = ?
                """,
                contractVersion,
                Timestamp.from(FIRST_SIGNED_AT),
                Timestamp.from(FIRST_SIGNED_AT),
                APPLICATION_ID
        )).isInstanceOf(DataIntegrityViolationException.class);

        LoanApplicationData unchanged = loanApplicationStore.findById(
                APPLICATION_ID).orElseThrow();
        assertThat(unchanged.contractSigned()).isFalse();
        assertThat(unchanged.contractVersion()).isNull();
        assertThat(unchanged.contractSignedAt()).isNull();
    }

    /**
     * Bypasses application validation layers using direct SQL to prove that PostgreSQL check
     * constraints reject partial tuples where contract_signed is true but version is null.
     */
    @Test
    void database_ShouldRejectContract_WhenSignedVersionIsMissing() {
        loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                UPDATE loan_application
                SET contract_signed = TRUE,
                    contract_version = NULL,
                    contract_signed_at = ?,
                    updated_at = ?
                WHERE id = ?
                """,
                Timestamp.from(FIRST_SIGNED_AT),
                Timestamp.from(FIRST_SIGNED_AT),
                APPLICATION_ID
        )).isInstanceOf(DataIntegrityViolationException.class);

        LoanApplicationData unchanged = loanApplicationStore.findById(
                APPLICATION_ID).orElseThrow();
        assertThat(unchanged.contractSigned()).isFalse();
        assertThat(unchanged.contractVersion()).isNull();
        assertThat(unchanged.contractSignedAt()).isNull();
    }

    /**
     * Verifies that when two concurrent threads attempt to sign the same application row
     * simultaneously, the database guard guarantees exactly one winner and one version bump.
     */
    @Test
    void applyContractSignature_ShouldAllowOneWinner_WhenTwoRequestsRace() throws Exception {
        LoanApplicationData before = loanApplicationStore.insert(
                application(APPLICATION_ID, LoanApplicationStatus.APPROVED));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = executor.submit(() -> applyWhenReleased(
                    ready,
                    start,
                    command("1.0", before.version(), FIRST_SIGNED_AT)));
            Future<Boolean> second = executor.submit(() -> applyWhenReleased(
                    ready,
                    start,
                    command("2.0", before.version(), SECOND_SIGNED_AT)));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Boolean> outcomes = List.of(
                    first.get(5, TimeUnit.SECONDS),
                    second.get(5, TimeUnit.SECONDS)
            );
            assertThat(outcomes).containsExactlyInAnyOrder(true, false);
        }

        LoanApplicationData stored = loanApplicationStore.findById(
                APPLICATION_ID).orElseThrow();
        Instant expectedTime = stored.contractVersion().equals("1.0")
                ? FIRST_SIGNED_AT
                : SECOND_SIGNED_AT;

        assertThat(stored.contractSigned()).isTrue();
        assertThat(stored.contractVersion()).isIn("1.0", "2.0");
        assertThat(stored.contractSignedAt()).isEqualTo(expectedTime);
        assertThat(stored.updatedAt()).isEqualTo(expectedTime);
        assertThat(stored.version()).isEqualTo(before.version() + 1);
    }

    /**
     * Coordinates synchronized execution across threads using CountDownLatch barriers.
     */
    private boolean applyWhenReleased(
            CountDownLatch ready,
            CountDownLatch start,
            ApplyContractSignatureCommand command) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent signing start signal timed out");
        }
        return loanApplicationStore.applyContractSignature(command);
    }

    /**
     * Constructs a signing command for testing against the canonical customer fixture.
     */
    private static ApplyContractSignatureCommand command(
            String contractVersion,
            long expectedVersion,
            Instant signedAt) {
        return new ApplyContractSignatureCommand(
                APPLICATION_ID,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                expectedVersion,
                contractVersion,
                signedAt
        );
    }

    /**
     * Creates a test application domain object initialized to a specific lifecycle status.
     */
    private static LoanApplicationData application(
            UUID applicationId,
            LoanApplicationStatus status) {
        Long approvedAmount = status == LoanApplicationStatus.APPROVED
                ? 50_000_000L
                : null;

        return new LoanApplicationData(
                applicationId,
                CUSTOMER_SUBJECT,
                CIF_CODE,
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                approvedAmount,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                false,
                null,
                null,
                CREATED_AT,
                0,
                CREATED_AT,
                CREATED_AT,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-" + applicationId,
                        LoanDocumentType.INCOME_PROOF,
                        CREATED_AT))
        );
    }
}

