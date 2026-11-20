package com.digitalbank.lending.simulator.fee;

import com.digitalbank.lending.simulator.fee.v1.CollectFeeRequest;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Checks the fee collection contract: the idempotency key from the metadata and the request body.
 * The correlation ID is checked earlier, by the gRPC security interceptor.
 */
final class FeeCollectionRequestValidator {

    private static final int MAX_DEBIT_ACCOUNT_REF_LENGTH = 64;
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    private static final Pattern UUID_V4_PATTERN = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");

    private FeeCollectionRequestValidator() {
    }

    /**
     * @param feeOperationId the raw {@code x-idempotency-key} value, or null when it is missing
     * @throws FeeProviderRequestException when the key or the request breaks the contract
     */
    static FeeCollectionCommand validate(CollectFeeRequest request, String feeOperationId) {
        boolean invalid = request == null
                || feeOperationId == null
                || !UUID_V4_PATTERN.matcher(feeOperationId).matches()
                || !request.getUnknownFields().asMap().isEmpty()
                || !UUID_PATTERN.matcher(request.getApplicationReference()).matches()
                || request.getDebitAccountRef().isBlank()
                || request.getDebitAccountRef().length() > MAX_DEBIT_ACCOUNT_REF_LENGTH
                || !request.hasFeeAmount()
                || !request.getFeeAmount().getUnknownFields().asMap().isEmpty()
                || request.getFeeAmount().getAmount() <= 0
                || !FeeOperationOutcome.CURRENCY.equals(request.getFeeAmount().getCurrency());

        if (invalid) {
            throw new FeeProviderRequestException();
        }

        return new FeeCollectionCommand(
                UUID.fromString(feeOperationId),
                UUID.fromString(request.getApplicationReference()),
                request.getDebitAccountRef(),
                request.getFeeAmount().getAmount(),
                request.getFeeAmount().getCurrency()
        );
    }
}
