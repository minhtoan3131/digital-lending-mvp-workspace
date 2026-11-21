package com.digitalbank.lending.saga.disbursement.application.port.out;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class FeeCollectionResultTest {

    @Test
    void collected_ShouldAcceptReference_WhenItHasSixtyFourCharacters() {
        assertThatCode(() -> new FeeCollectionResult.Collected("f".repeat(64)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void collected_ShouldRejectReference_WhenItIsMissingOrBlank(String reference) {
        assertThatThrownBy(() -> new FeeCollectionResult.Collected(reference))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void collected_ShouldRejectReference_WhenItIsLongerThanSixtyFourCharacters() {
        assertThatThrownBy(() -> new FeeCollectionResult.Collected("f".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void retryable_ShouldRejectResult_WhenReasonIsNull() {
        assertThatThrownBy(() -> new FeeCollectionResult.Retryable(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("reason must not be null");
    }
}
