package com.digitalbank.lending.bff.loanapplication.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Protects the rules that the confirmation command keeps for every caller. */
class ConfirmDisbursementCommandTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID KEY = UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final RequestContext CONTEXT = new RequestContext(
            "11111111-1111-4111-8111-111111111111",
            Instant.parse("2026-11-17T10:40:00Z"),
            new CustomerIdentity("customer-user-001", "CIF000001", "ACCOUNT001", Set.of()));

    @ParameterizedTest(name = "amount {0}")
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void create_ShouldRejectCommand_WhenAmountIsNotAboveZero(long amount) {
        assertThatThrownBy(() -> new ConfirmDisbursementCommand(
                CONTEXT, APPLICATION_ID, KEY, amount))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_ShouldRejectCommand_WhenKeyIsNotUuidV4() {
        UUID versionOne = UUID.fromString("55555555-5555-1555-8555-555555555555");

        assertThatThrownBy(() -> new ConfirmDisbursementCommand(
                CONTEXT, APPLICATION_ID, versionOne, 40_000_000L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void create_ShouldRejectCommand_WhenKeyIsMissing() {
        assertThatThrownBy(() -> new ConfirmDisbursementCommand(
                CONTEXT, APPLICATION_ID, null, 40_000_000L))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void toString_ShouldHideIdentityKeyAndAmount_WhenCommandIsPrinted() {
        var command = new ConfirmDisbursementCommand(CONTEXT, APPLICATION_ID, KEY, 40_000_000L);

        assertThat(command.toString())
                .contains(APPLICATION_ID.toString())
                .doesNotContain("customer-user-001", "CIF000001", KEY.toString(), "40000000");
    }
}
