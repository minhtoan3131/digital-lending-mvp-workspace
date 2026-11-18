package com.digitalbank.lending.saga.disbursement.application.service;

import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.APPROVED_AMOUNT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.CORRELATION_ID;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.command;
import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects what the fingerprint includes: the application ID and the amount only.
 */
class ConfirmDisbursementFingerprintTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID OTHER_APPLICATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Test
    void from_ShouldUseCurrentVersionAndSha256Hex_WhenCommandIsValid() {
        ConfirmDisbursementFingerprint fingerprint =
                ConfirmDisbursementFingerprint.from(command(APPLICATION_ID));

        assertThat(fingerprint.version())
                .isEqualTo(ConfirmDisbursementFingerprint.CURRENT_VERSION);
        assertThat(fingerprint.hash()).matches("^[0-9a-f]{64}$");
    }

    @Test
    void from_ShouldChangeHash_WhenApplicationIdChanges() {
        String original = ConfirmDisbursementFingerprint.from(command(APPLICATION_ID)).hash();

        String changed = ConfirmDisbursementFingerprint.from(command(OTHER_APPLICATION_ID)).hash();

        assertThat(changed).isNotEqualTo(original);
    }

    @Test
    void from_ShouldChangeHash_WhenAmountChanges() {
        String original = ConfirmDisbursementFingerprint.from(command(APPLICATION_ID)).hash();

        String changed = ConfirmDisbursementFingerprint
                .from(command(APPLICATION_ID, IDEMPOTENCY_KEY, APPROVED_AMOUNT + 1)).hash();

        assertThat(changed).isNotEqualTo(original);
    }

    @Test
    void from_ShouldKeepHash_WhenOnlyIdentityAndTraceValuesChange() {
        ConfirmDisbursementCommand other = new ConfirmDisbursementCommand(
                APPLICATION_ID,
                "customer-user-002",
                "CIF000002",
                UUID.fromString("66666666-6666-4666-8666-666666666666"),
                UUID.fromString("55555555-5555-4555-8555-555555555555"),
                APPROVED_AMOUNT);

        ConfirmDisbursementFingerprint original =
                ConfirmDisbursementFingerprint.from(command(APPLICATION_ID));

        assertThat(CORRELATION_ID).isNotEqualTo(other.correlationId());
        assertThat(ConfirmDisbursementFingerprint.from(other)).isEqualTo(original);
    }
}
