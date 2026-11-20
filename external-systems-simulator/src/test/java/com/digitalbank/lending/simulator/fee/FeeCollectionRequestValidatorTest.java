package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.fee.v1.CollectFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.Money;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the fee collection request contract.
 */
class FeeCollectionRequestValidatorTest {

    private static final String FEE_OPERATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String APPLICATION_REFERENCE = "22222222-2222-4222-8222-222222222222";

    @Test
    void validate_ShouldReturnCommand_WhenRequestIsValid() {
        FeeCollectionCommand command =
                FeeCollectionRequestValidator.validate(validRequest(), FEE_OPERATION_ID);

        assertThat(command.feeOperationId()).isEqualTo(UUID.fromString(FEE_OPERATION_ID));
        assertThat(command.applicationReference())
                .isEqualTo(UUID.fromString(APPLICATION_REFERENCE));
        assertThat(command.debitAccountRef()).isEqualTo("ACC-001");
        assertThat(command.feeAmount()).isEqualTo(100_000L);
        assertThat(command.currency()).isEqualTo("VND");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "not-a-uuid",
            "11111111-1111-1111-8111-111111111111",
            "11111111-1111-4111-c111-111111111111",
            "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA"
    })
    void validate_ShouldRejectRequest_WhenFeeOperationIdIsNotUuidV4(String feeOperationId) {
        assertInvalid(validRequest(), feeOperationId);
    }

    @Test
    void validate_ShouldRejectRequest_WhenApplicationReferenceIsNotUuid() {
        CollectFeeRequest request = validRequest().toBuilder()
                .setApplicationReference("not-a-uuid")
                .build();

        assertInvalid(request, FEE_OPERATION_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void validate_ShouldRejectRequest_WhenDebitAccountRefIsBlank(String debitAccountRef) {
        CollectFeeRequest request = validRequest().toBuilder()
                .setDebitAccountRef(debitAccountRef)
                .build();

        assertInvalid(request, FEE_OPERATION_ID);
    }

    @Test
    void validate_ShouldRejectRequest_WhenDebitAccountRefIsTooLong() {
        CollectFeeRequest request = validRequest().toBuilder()
                .setDebitAccountRef("A".repeat(65))
                .build();

        assertInvalid(request, FEE_OPERATION_ID);
    }

    @Test
    void validate_ShouldRejectRequest_WhenFeeAmountIsMissing() {
        CollectFeeRequest request = validRequest().toBuilder().clearFeeAmount().build();

        assertInvalid(request, FEE_OPERATION_ID);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void validate_ShouldRejectRequest_WhenFeeAmountIsNotPositive(long amount) {
        assertInvalid(requestWithFee(amount, "VND"), FEE_OPERATION_ID);
    }

    @Test
    void validate_ShouldRejectRequest_WhenCurrencyIsNotVnd() {
        assertInvalid(requestWithFee(100_000L, "USD"), FEE_OPERATION_ID);
    }

    private static void assertInvalid(CollectFeeRequest request, String feeOperationId) {
        assertThatThrownBy(() -> FeeCollectionRequestValidator.validate(request, feeOperationId))
                .isInstanceOf(FeeProviderRequestException.class);
    }

    private static CollectFeeRequest validRequest() {
        return requestWithFee(100_000L, "VND");
    }

    private static CollectFeeRequest requestWithFee(long amount, String currency) {
        return CollectFeeRequest.newBuilder()
                .setApplicationReference(APPLICATION_REFERENCE)
                .setDebitAccountRef("ACC-001")
                .setFeeAmount(Money.newBuilder().setAmount(amount).setCurrency(currency))
                .build();
    }
}
