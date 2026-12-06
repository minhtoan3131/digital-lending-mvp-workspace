package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeeRefundOutcome;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.Money;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.RefundFeeRequest;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.RefundFeeResponse;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRetryReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks the refund gRPC contract. Only a valid refund confirmation can finish the refund.
 */
class SimulatorFeeRefundAdapterTest {

    private static final UUID REFUND_OPERATION_ID =
            UUID.fromString("5f0c2d9e-3c1b-4f5a-9d6e-7a1b2c3d4e5f");
    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("6f0c2d9e-3c1b-4f5a-9d6e-7a1b2c3d4e5f");
    private static final UUID APPLICATION_ID =
            UUID.fromString("8bc1ad37-a0b4-46b1-a719-3864d55f406a");
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final FeeRefundRequest REQUEST = new FeeRefundRequest(
            REFUND_OPERATION_ID, FEE_OPERATION_ID, APPLICATION_ID,
            new DisbursementFee(100_000L, "VND"), CORRELATION_ID);
    private static final Duration DEADLINE = Duration.ofSeconds(2);
    private static final ServiceToken TOKEN =
            new ServiceToken("service-token", "Bearer", Instant.parse("2026-08-07T01:00:00Z"));

    private final AtomicReference<Metadata> receivedHeaders = new AtomicReference<>();
    private final AtomicReference<RefundFeeRequest> receivedBody = new AtomicReference<>();
    private Server server;
    private ManagedChannel channel;

    @AfterEach
    void stopGrpc() {
        if (channel != null) {
            channel.shutdownNow();
        }
        if (server != null) {
            server.shutdownNow();
        }
    }

    /**
     * The refund ID is the idempotency key. The original collection ID belongs in the body.
     */
    @Test
    void refund_ShouldSendExactRequestAndMapConfirmation() throws IOException {
        AtomicReference<ServiceTokenOperation> requestedOperation = new AtomicReference<>();
        respondWith(refunded("REFUND-1"));
        var adapter = adapter(DEADLINE, operation -> {
            requestedOperation.set(operation);
            return TOKEN;
        });

        assertThat(adapter.refund(REQUEST)).isEqualTo(new FeeRefundResult.Refunded("REFUND-1"));

        assertThat(requestedOperation).hasValue(ServiceTokenOperation.FEE);
        assertThat(receivedBody).hasValue(RefundFeeRequest.newBuilder()
                .setFeeOperationId(FEE_OPERATION_ID.toString())
                .setApplicationReference(APPLICATION_ID.toString())
                .setRefundAmount(Money.newBuilder().setAmount(100_000L).setCurrency("VND").build())
                .build());
        Metadata headers = receivedHeaders.get();
        assertThat(header(headers, "authorization")).isEqualTo("Bearer service-token");
        assertThat(header(headers, "x-correlation-id")).isEqualTo(CORRELATION_ID.toString());
        assertThat(header(headers, "x-idempotency-key")).isEqualTo(REFUND_OPERATION_ID.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "DEADLINE_EXCEEDED, TIMEOUT",
            "UNAVAILABLE, UNAVAILABLE",
            "CANCELLED, UNAVAILABLE"
    })
    void refund_ShouldReturnRetryable_WhenGrpcStatusIsTemporary(
            Status.Code code, FeeRefundRetryReason reason) throws IOException {
        start((request, observer) -> observer.onError(code.toStatus().asRuntimeException()));

        assertThat(adapter(DEADLINE).refund(REQUEST))
                .isEqualTo(new FeeRefundResult.Retryable(reason));
    }

    @ParameterizedTest
    @EnumSource(
            value = Status.Code.class,
            names = {"OK", "DEADLINE_EXCEEDED", "UNAVAILABLE", "CANCELLED", "INVALID_ARGUMENT"},
            mode = EnumSource.Mode.EXCLUDE)
    void refund_ShouldReturnRetryable_WhenGrpcStatusIsUnexpected(Status.Code code)
            throws IOException {
        start((request, observer) -> observer.onError(code.toStatus().asRuntimeException()));

        assertThat(adapter(DEADLINE).refund(REQUEST))
                .isEqualTo(new FeeRefundResult.Retryable(FeeRefundRetryReason.UNEXPECTED_STATUS));
    }

    /**
     * The fee service answers {@code INVALID_ARGUMENT} when it refuses the request values, for
     * example a refund operation ID that was used with other values. A retry cannot help.
     */
    @Test
    void refund_ShouldReturnRequestRejected_WhenServiceRefusesTheRequest() throws IOException {
        start((request, observer) -> observer.onError(
                Status.INVALID_ARGUMENT.withDescription("mismatch").asRuntimeException()));

        assertThat(adapter(DEADLINE).refund(REQUEST))
                .isEqualTo(new FeeRefundResult.RequestRejected());
    }

    @Test
    void refund_ShouldReturnTimeout_WhenTheProviderDoesNotRespond() throws IOException {
        start((request, observer) -> {
            // Keep the call open so the client deadline ends it.
        });

        assertThat(adapter(Duration.ofMillis(50)).refund(REQUEST))
                .isEqualTo(new FeeRefundResult.Retryable(FeeRefundRetryReason.TIMEOUT));
    }

    @ParameterizedTest
    @MethodSource("invalidResponses")
    void refund_ShouldReturnRetryable_WhenConfirmationIsInvalid(RefundFeeResponse response)
            throws IOException {
        respondWith(response);

        assertThat(adapter(DEADLINE).refund(REQUEST))
                .isEqualTo(new FeeRefundResult.Retryable(FeeRefundRetryReason.INVALID_RESPONSE));
    }

    @Test
    void refund_ShouldSkipTheRpc_WhenTheTokenIsUnavailable() throws IOException {
        respondWith(refunded("REFUND-1"));
        var adapter = adapter(DEADLINE, operation -> {
            throw new ServiceTokenUnavailableException("Token failure for a test");
        });

        assertThat(adapter.refund(REQUEST))
                .isEqualTo(new FeeRefundResult.Retryable(FeeRefundRetryReason.TOKEN_UNAVAILABLE));
        assertThat(receivedHeaders.get()).isNull();
    }

    private static Stream<RefundFeeResponse> invalidResponses() {
        return Stream.of(
                RefundFeeResponse.newBuilder().setRefundReference("REFUND-1").build(),
                RefundFeeResponse.newBuilder().setOutcomeValue(99)
                        .setRefundReference("REFUND-1").build(),
                RefundFeeResponse.newBuilder()
                        .setOutcome(FeeRefundOutcome.FEE_REFUND_OUTCOME_REFUNDED).build(),
                refunded(" "),
                refunded("x".repeat(65)));
    }

    private static RefundFeeResponse refunded(String reference) {
        return RefundFeeResponse.newBuilder()
                .setOutcome(FeeRefundOutcome.FEE_REFUND_OUTCOME_REFUNDED)
                .setRefundReference(reference)
                .build();
    }

    private void respondWith(RefundFeeResponse response) throws IOException {
        start((request, observer) -> {
            observer.onNext(response);
            observer.onCompleted();
        });
    }

    private void start(BiConsumer<RefundFeeRequest, StreamObserver<RefundFeeResponse>> handler)
            throws IOException {
        ServerInterceptor recorder = new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call,
                    Metadata headers,
                    ServerCallHandler<ReqT, RespT> next) {
                receivedHeaders.set(headers);
                return next.startCall(call, headers);
            }
        };
        var service = new FeePostingServiceGrpc.FeePostingServiceImplBase() {
            @Override
            public void refundFee(RefundFeeRequest request,
                    StreamObserver<RefundFeeResponse> observer) {
                receivedBody.set(request);
                handler.accept(request, observer);
            }
        };
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).intercept(recorder).addService(service)
                .build().start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    private static String header(Metadata headers, String name) {
        return headers.get(Metadata.Key.of(name, Metadata.ASCII_STRING_MARSHALLER));
    }

    private SimulatorFeeRefundAdapter adapter(Duration deadline) {
        return adapter(deadline, operation -> TOKEN);
    }

    private SimulatorFeeRefundAdapter adapter(
            Duration deadline, ServiceTokenProvider tokenProvider) {
        var properties = new DisbursementProviderProperties(
                deadline, Duration.ofMillis(500), Duration.ofSeconds(2));
        return new SimulatorFeeRefundAdapter(channel, tokenProvider, properties);
    }
}
