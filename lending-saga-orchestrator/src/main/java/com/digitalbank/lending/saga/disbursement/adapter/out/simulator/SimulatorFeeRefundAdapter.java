package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeeRefundOutcome;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.Money;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.RefundFeeRequest;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.RefundFeeResponse;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.RefundDisbursementFeePort;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Requests a fee refund over the Simulator fee service. Only a REFUNDED response with a valid
 * reference confirms the refund. An unclear result can be tried again with the same operation ID.
 * {@code INVALID_ARGUMENT} is not unclear: the service refused the request, so the adapter returns
 * {@link FeeRefundResult.RequestRejected} instead of a retry.
 */
@Component
final class SimulatorFeeRefundAdapter implements RefundDisbursementFeePort {

    private static final Logger LOGGER = LoggerFactory.getLogger(SimulatorFeeRefundAdapter.class);

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> CORRELATION_ID =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> IDEMPOTENCY_KEY =
            Metadata.Key.of("x-idempotency-key", Metadata.ASCII_STRING_MARSHALLER);

    private final Channel channel;
    private final ServiceTokenProvider tokenProvider;
    private final DisbursementProviderProperties properties;

    SimulatorFeeRefundAdapter(
            @Qualifier("disbursementFeeChannel") Channel channel,
            ServiceTokenProvider tokenProvider,
            DisbursementProviderProperties properties) {
        this.channel = channel;
        this.tokenProvider = tokenProvider;
        this.properties = properties;
    }

    @Override
    public FeeRefundResult refund(FeeRefundRequest request) {
        ServiceToken token;
        try {
            token = tokenProvider.getToken(ServiceTokenOperation.FEE);
        } catch (ServiceTokenUnavailableException exception) {
            return new FeeRefundResult.Retryable(FeeRefundRetryReason.TOKEN_UNAVAILABLE);
        }

        Metadata metadata = new Metadata();
        metadata.put(AUTHORIZATION, token.authorizationHeaderValue());
        metadata.put(CORRELATION_ID, request.correlationId().toString());
        metadata.put(IDEMPOTENCY_KEY, request.refundOperationId().toString());

        var stub = FeePostingServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata))
                .withDeadlineAfter(properties.grpcDeadline().toMillis(), MILLISECONDS);
        try {
            return fromResponse(stub.refundFee(body(request)));
        } catch (StatusRuntimeException exception) {
            return fromStatus(exception.getStatus().getCode(), request);
        }
    }

    private static RefundFeeRequest body(FeeRefundRequest request) {
        return RefundFeeRequest.newBuilder()
                .setFeeOperationId(request.feeOperationId().toString())
                .setApplicationReference(request.loanApplicationId().toString())
                .setRefundAmount(Money.newBuilder()
                        .setAmount(request.fee().amount())
                        .setCurrency(request.fee().currency())
                        .build())
                .build();
    }

    private static FeeRefundResult fromResponse(RefundFeeResponse response) {
        if (response.getOutcome() == FeeRefundOutcome.FEE_REFUND_OUTCOME_REFUNDED) {
            try {
                return new FeeRefundResult.Refunded(response.getRefundReference());
            } catch (IllegalArgumentException exception) {
                return new FeeRefundResult.Retryable(FeeRefundRetryReason.INVALID_RESPONSE);
            }
        }
        return new FeeRefundResult.Retryable(FeeRefundRetryReason.INVALID_RESPONSE);
    }

    /**
     * {@code INVALID_ARGUMENT} means the service refused the request values, whatever its state.
     * The same request with the same operation ID would be refused again.
     */
    private static FeeRefundResult fromStatus(Status.Code code, FeeRefundRequest request) {
        if (code == Status.Code.INVALID_ARGUMENT) {
            LOGGER.error(
                    "The fee refund request was refused. applicationId={}, refundOperationId={}, "
                            + "correlationId={}",
                    request.loanApplicationId(), request.refundOperationId(),
                    request.correlationId());
            return new FeeRefundResult.RequestRejected();
        }
        FeeRefundRetryReason reason = switch (code) {
            case DEADLINE_EXCEEDED -> FeeRefundRetryReason.TIMEOUT;
            case UNAVAILABLE, CANCELLED -> FeeRefundRetryReason.UNAVAILABLE;
            default -> {
                LOGGER.error(
                        "The fee refund returned an unexpected gRPC status. "
                                + "applicationId={}, refundOperationId={}, "
                                + "correlationId={}, status={}",
                        request.loanApplicationId(), request.refundOperationId(),
                        request.correlationId(), code);
                yield FeeRefundRetryReason.UNEXPECTED_STATUS;
            }
        };
        return new FeeRefundResult.Retryable(reason);
    }
}
