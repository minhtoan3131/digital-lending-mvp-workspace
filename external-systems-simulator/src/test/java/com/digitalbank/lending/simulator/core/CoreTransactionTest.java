package com.digitalbank.lending.simulator.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
                Instant.parse("2026-11-21T08:30:00Z")
        );
    }
}
