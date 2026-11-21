package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.CollectFeeRequest;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.CollectFeeResponse;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.Money;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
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
 * Collects the disbursement fee in the Simulator fee system over gRPC.
 *
 * <p>It adds the service token and the metadata, sets a deadline, and turns every answer into a
 * {@link FeeCollectionResult}. Only a clear DECLINED answer is a decline. Every other problem is
 * {@link FeeCollectionResult.Retryable}, because a wrong token or request does not mean the
 * customer was refused. It does not throw for expected problems.</p>
 */
@Component
final class SimulatorFeeCollectionAdapter implements CollectDisbursementFeePort {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(SimulatorFeeCollectionAdapter.class);

    private static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of(
            "authorization",
            Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> CORRELATION_ID = Metadata.Key.of(
            "x-correlation-id",
            Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> IDEMPOTENCY_KEY = Metadata.Key.of(
            "x-idempotency-key",
            Metadata.ASCII_STRING_MARSHALLER);

    private final Channel channel;
    private final ServiceTokenProvider tokenProvider;
    private final DisbursementProviderProperties properties;

    SimulatorFeeCollectionAdapter(
            @Qualifier("disbursementFeeChannel") Channel channel,
            ServiceTokenProvider tokenProvider,
            DisbursementProviderProperties properties) {
        this.channel = channel;
        this.tokenProvider = tokenProvider;
        this.properties = properties;
    }

    @Override
    public FeeCollectionResult collect(FeeCollectionRequest request) {
        ServiceToken token;
        try {
            token = tokenProvider.getToken(ServiceTokenOperation.FEE);
        } catch (ServiceTokenUnavailableException exception) {
            return retry(FeeCollectionRetryReason.TOKEN_UNAVAILABLE);
        }

        Metadata metadata = new Metadata();
        metadata.put(AUTHORIZATION, token.authorizationHeaderValue());
        metadata.put(CORRELATION_ID, request.correlationId().toString());
        metadata.put(IDEMPOTENCY_KEY, request.feeOperationId().toString());

        FeePostingServiceGrpc.FeePostingServiceBlockingStub stub =
                FeePostingServiceGrpc.newBlockingStub(channel)
                        .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata))
                        .withDeadlineAfter(properties.grpcDeadline().toMillis(), MILLISECONDS);

        try {
            return fromResponse(stub.collectFee(body(request)));
        } catch (StatusRuntimeException exception) {
            return fromStatus(exception.getStatus().getCode(), request);
        }
    }

    private static CollectFeeRequest body(FeeCollectionRequest request) {
        return CollectFeeRequest.newBuilder()
                .setApplicationReference(request.loanApplicationId().toString())
                .setDebitAccountRef(request.debitAccountRef())
                .setFeeAmount(Money.newBuilder()
                        .setAmount(request.fee().amount())
                        .setCurrency(request.fee().currency())
                        .build())
                .build();
    }

    private static FeeCollectionResult fromResponse(CollectFeeResponse response) {
        return switch (response.getOutcome()) {
            case FEE_COLLECTION_OUTCOME_COLLECTED ->
                    collected(response.getTransactionReference());
            case FEE_COLLECTION_OUTCOME_DECLINED -> new FeeCollectionResult.Declined();
            case FEE_COLLECTION_OUTCOME_UNSPECIFIED, UNRECOGNIZED ->
                    retry(FeeCollectionRetryReason.INVALID_RESPONSE);
        };
    }

    /**
     * {@code Collected} rejects a blank or too long reference. Such a reference means the
     * response is broken.
     */
    private static FeeCollectionResult collected(String reference) {
        try {
            return new FeeCollectionResult.Collected(reference);
        } catch (IllegalArgumentException exception) {
            return retry(FeeCollectionRetryReason.INVALID_RESPONSE);
        }
    }

    private static FeeCollectionResult fromStatus(
            Status.Code code,
            FeeCollectionRequest request) {
        return switch (code) {
            case DEADLINE_EXCEEDED -> retry(FeeCollectionRetryReason.TIMEOUT);
            case UNAVAILABLE, CANCELLED -> retry(FeeCollectionRetryReason.UNAVAILABLE);
            default -> {
                LOGGER.error(
                        "The fee system returned an unexpected gRPC status. "
                                + "applicationId={}, correlationId={}, status={}",
                        request.loanApplicationId(),
                        request.correlationId(),
                        code);
                yield retry(FeeCollectionRetryReason.UNEXPECTED_STATUS);
            }
        };
    }

    private static FeeCollectionResult retry(FeeCollectionRetryReason reason) {
        return new FeeCollectionResult.Retryable(reason);
    }
}
