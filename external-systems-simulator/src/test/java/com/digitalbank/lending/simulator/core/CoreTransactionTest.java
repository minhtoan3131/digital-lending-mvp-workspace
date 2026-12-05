package com.digitalbank.lending.simulator.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CoreTransactionTest {

    private static final UUID CLIENT_TRANSACTION_REF =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");

    @Test
    void constructor_ShouldCreateTransaction_WhenValuesAreValid() {
        CoreTransaction transaction = CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF);

        assertThat(transaction.status()).isEqualTo(CoreTransaction.Status.BOOKED);
        assertThat(transaction.hostTransactionId())
                .isEqualTo(CoreTransactionTestData.HOST_TRANSACTION_ID);
    }

    @Test
    void constructor_ShouldRejectTransaction_WhenClientTransactionRefIsNull() {
        assertThatThrownBy(() -> create(null, "CORE-1", 1, "704"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "[{index}] rejects host transaction ID ''{0}''")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void constructor_ShouldRejectTransaction_WhenHostTransactionIdIsBlank(String hostTransactionId) {
        assertThatThrownBy(() -> create(CLIENT_TRANSACTION_REF, hostTransactionId, 1, "704"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectTransaction_WhenHostTransactionIdIsTooLong() {
        String tooLong = "x".repeat(CoreTransaction.MAX_HOST_TRANSACTION_ID_LENGTH + 1);

        assertThatThrownBy(() -> create(CLIENT_TRANSACTION_REF, tooLong, 1, "704"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "[{index}] rejects amount {0}")
    @ValueSource(longs = {0, -1})
    void constructor_ShouldRejectTransaction_WhenAmountIsNotPositive(long amount) {
        assertThatThrownBy(() -> create(CLIENT_TRANSACTION_REF, "CORE-1", amount, "704"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "[{index}] rejects currency code ''{0}''")
    @NullAndEmptySource
    @ValueSource(strings = {"VND", "840"})
    void constructor_ShouldRejectTransaction_WhenCurrencyCodeIsNot704(String currencyCode) {
        assertThatThrownBy(() -> create(CLIENT_TRANSACTION_REF, "CORE-1", 1, currencyCode))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldCreateRejection_WhenOnlyRejectionFieldsArePresent() {
        Instant rejectedAt = CoreTransactionTestData.BOOKED_AT;
        CoreTransaction transaction = new CoreTransaction(CLIENT_TRANSACTION_REF, null,
                CoreTransaction.Status.REJECTED, 1, "704", null, "ACCOUNT_CLOSED", rejectedAt);

        assertThat(transaction.rejectionCode()).isEqualTo("ACCOUNT_CLOSED");
        assertThat(transaction.rejectedAt()).isEqualTo(rejectedAt);
        assertThat(transaction.hostTransactionId()).isNull();
        assertThat(transaction.bookedAt()).isNull();
    }

    /** Each outcome requires its own fields and forbids fields from the other outcome. */
    @ParameterizedTest
    @MethodSource("invalidOutcomes")
    void constructor_ShouldRejectInvalidOutcomeFields(
            CoreTransaction.Status status, String hostId, Instant bookedAt,
            String rejectionCode, Instant rejectedAt) {
        assertThatThrownBy(() -> new CoreTransaction(CLIENT_TRANSACTION_REF, hostId,
                status, 1, "704", bookedAt, rejectionCode, rejectedAt))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Stream<Arguments> invalidOutcomes() {
        Instant time = CoreTransactionTestData.BOOKED_AT;
        CoreTransaction.Status booked = CoreTransaction.Status.BOOKED;
        CoreTransaction.Status rejected = CoreTransaction.Status.REJECTED;
        return Stream.of(
                arguments(booked, "CORE-1", null, null, null),
                arguments(booked, "CORE-1", time, "ACCOUNT_CLOSED", null),
                arguments(booked, "CORE-1", time, null, time),
                arguments(rejected, "CORE-1", null, "ACCOUNT_CLOSED", time),
                arguments(rejected, null, time, "ACCOUNT_CLOSED", time),
                arguments(rejected, null, null, null, time),
                arguments(rejected, null, null, " \t", time),
                arguments(rejected, null, null, "X".repeat(33), time),
                arguments(rejected, null, null, "ACCOUNT_CLOSED", null));
    }

    private static CoreTransaction create(
            UUID clientTransactionRef,
            String hostTransactionId,
            long amount,
            String currencyCode
    ) {
        return new CoreTransaction(
                clientTransactionRef,
                hostTransactionId,
                CoreTransaction.Status.BOOKED,
                amount,
                currencyCode,
                CoreTransactionTestData.BOOKED_AT,
                null,
                null);
    }
}
