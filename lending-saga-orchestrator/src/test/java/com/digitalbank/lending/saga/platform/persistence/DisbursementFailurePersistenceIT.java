package com.digitalbank.lending.saga.platform.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.loanapplication.api.FailDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Checks that failing a disbursement changes an application only when every guard matches.
 *
 * <p>Each rejected case breaks one guard and keeps the others valid. The tests run on PostgreSQL
 * and do not use a test transaction, so they see real committed data.</p>
 */
@Timeout(20)
class DisbursementFailurePersistenceIT extends AbstractSagaSpringBootIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID MISSING_APPLICATION_ID =
            UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant SIGNED_AT = Instant.parse("2026-11-17T10:01:00Z");
    private static final Instant FAILED_AT = Instant.parse("2026-11-17T10:03:00Z");

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Test
    void failDisbursement_ShouldMoveToDisbursementFailed_WhenAllGuardsMatch() {
        LoanApplicationData before = loanApplicationStore.insert(
                application(LoanApplicationStatus.DISBURSING));

        boolean failed = loanApplicationStore.failDisbursement(command(before.version()));
        LoanApplicationData after = loanApplicationStore.findById(APPLICATION_ID).orElseThrow();

        assertThat(failed).isTrue();
        assertThat(after.applicationStatus()).isEqualTo(LoanApplicationStatus.DISBURSEMENT_FAILED);
        assertThat(after.version()).isEqualTo(before.version() + 1);
        assertThat(after.updatedAt()).isEqualTo(FAILED_AT);
        assertThat(after.approvedAmount()).isEqualTo(before.approvedAmount());
        assertThat(after.contractSigned()).isTrue();
        assertThat(after.contractVersion()).isEqualTo(before.contractVersion());
        assertThat(after.contractSignedAt()).isEqualTo(before.contractSignedAt());
        assertThat(after.createdAt()).isEqualTo(before.createdAt());
        assertThat(after.documents()).isEqualTo(before.documents());
    }

    @Test
    void failDisbursement_ShouldReturnFalse_WhenVersionIsOld() {
        LoanApplicationData before = loanApplicationStore.insert(
                application(LoanApplicationStatus.DISBURSING));

        boolean failed = loanApplicationStore.failDisbursement(command(before.version() + 1));

        assertThat(failed).isFalse();
        assertUnchanged(before);
    }

    @ParameterizedTest
    @EnumSource(
            value = LoanApplicationStatus.class,
            names = "DISBURSING",
            mode = EnumSource.Mode.EXCLUDE)
    void failDisbursement_ShouldReturnFalse_WhenStatusIsNotDisbursing(
            LoanApplicationStatus status) {
        LoanApplicationData before = loanApplicationStore.insert(application(status));

        boolean failed = loanApplicationStore.failDisbursement(command(before.version()));

        assertThat(failed).isFalse();
        assertUnchanged(before);
    }

    @Test
    void failDisbursement_ShouldReturnFalse_WhenApplicationDoesNotExist() {
        loanApplicationStore.insert(application(LoanApplicationStatus.DISBURSING));

        boolean failed = loanApplicationStore.failDisbursement(
                new FailDisbursementCommand(MISSING_APPLICATION_ID, 0, FAILED_AT));

        assertThat(failed).isFalse();
    }

    @Test
    void failDisbursement_ShouldReturnFalse_WhenCalledTwiceWithSameVersion() {
        LoanApplicationData before = loanApplicationStore.insert(
                application(LoanApplicationStatus.DISBURSING));
        assertThat(loanApplicationStore.failDisbursement(command(before.version()))).isTrue();

        boolean secondFailed = loanApplicationStore.failDisbursement(command(before.version()));
        LoanApplicationData after = loanApplicationStore.findById(APPLICATION_ID).orElseThrow();

        assertThat(secondFailed).isFalse();
        assertThat(after.applicationStatus()).isEqualTo(LoanApplicationStatus.DISBURSEMENT_FAILED);
        assertThat(after.version()).isEqualTo(before.version() + 1);
    }

    private void assertUnchanged(LoanApplicationData before) {
        LoanApplicationData after = loanApplicationStore.findById(APPLICATION_ID).orElseThrow();

        assertThat(after).isEqualTo(before);
    }

    private static FailDisbursementCommand command(long expectedVersion) {
        return new FailDisbursementCommand(APPLICATION_ID, expectedVersion, FAILED_AT);
    }

    private static LoanApplicationData application(LoanApplicationStatus status) {
        boolean hasApprovedAmount = status != LoanApplicationStatus.PENDING_EVALUATION
                && status != LoanApplicationStatus.MANUAL_REVIEW
                && status != LoanApplicationStatus.REJECTED;

        return new LoanApplicationData(
                APPLICATION_ID,
                "customer-user-001",
                "CIF000001",
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                hasApprovedAmount ? 50_000_000L : null,
                "VND",
                24,
                "Personal expenses",
                "ACC-000001",
                status,
                true,
                "1.0",
                SIGNED_AT,
                CREATED_AT,
                0,
                CREATED_AT,
                CREATED_AT,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-" + APPLICATION_ID,
                        LoanDocumentType.INCOME_PROOF,
                        CREATED_AT))
        );
    }
}
