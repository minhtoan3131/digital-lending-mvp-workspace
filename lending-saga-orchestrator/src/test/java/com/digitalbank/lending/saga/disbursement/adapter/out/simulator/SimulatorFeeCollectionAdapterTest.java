package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.CollectFeeRequest;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.CollectFeeResponse;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeeCollectionOutcome;
import com.digitalbank.lending.saga.disbursement.adapter.out.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import io.grpc.BindableService;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks how the fee adapter sends a request and maps every answer, using an in-process gRPC
 * server. Only a clear DECLINED answer may become a decline. Every other problem must be a retry.
 */
class SimulatorFeeCollectionAdapterTest {

    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("5f0c2d9e-3c1b-4f5a-9d6e-7a1b2c3d4e5f");
    private static final UUID APPLICATION_ID =
            UUID.fromString("8bc1ad37-a0b4-46b1-a719-3864d55f406a");
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final FeeCollectionRequest REQUEST = new FeeCollectionRequest(
            FEE_OPERATION_ID,
            APPLICATION_ID,
            "ACC-000001",
            new DisbursementFee(100_000L, "VND"),
            CORRELATION_ID);

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> CORRELATION_HEADER =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> IDEMPOTENCY_HEADER =
            Metadata.Key.of("x-idempotency-key", Metadata.ASCII_STRING_MARSHALLER);

    private final AtomicReference<Metadata> receivedHeaders = new AtomicReference<>();
    private final AtomicReference<CollectFeeRequest> receivedBody = new AtomicReference<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private Server server;
    private ManagedChannel channel;

    @AfterEach
    void stopGrpc() {
        release.countDown();
        if (channel != null) {
            channel.shutdownNow();
        }
        if (server != null) {
            server.shutdownNow();
        }
    }

    @Test
    void collect_ShouldReturnCollected_WhenFeeSystemCollectsTheFee() throws Exception {
        start(body -> collectedWith("FEE-TXN-0001"));

        assertThat(adapter(Duration.ofSeconds(2)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Collected("FEE-TXN-0001"));
    }

    @Test
    void collect_ShouldReturnDeclined_WhenFeeSystemDeclinesTheFee() throws Exception {
        start(body -> CollectFeeResponse.newBuilder()
                .setOutcome(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_DECLINED)
                .build());

        assertThat(adapter(Duration.ofSeconds(2)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Declined());
    }

    @Test
    void collect_ShouldSendApplicationAccountAndFee_WhenCalled() throws Exception {
        start(body -> {
            receivedBody.set(body);
            return collectedWith("FEE-TXN-0001");
        });

        adapter(Duration.ofSeconds(2)).collect(REQUEST);

        CollectFeeRequest body = receivedBody.get();
        assertThat(body.getApplicationReference()).isEqualTo(APPLICATION_ID.toString());
        assertThat(body.getDebitAccountRef()).isEqualTo("ACC-000001");
        assertThat(body.getFeeAmount().getAmount()).isEqualTo(100_000L);
        assertThat(body.getFeeAmount().getCurrency()).isEqualTo("VND");
    }

    /**
     * The fee operation ID is the idempotency key, so a second call cannot collect the fee twice.
     * The correlation ID is the one stored on the ticket.
     */
    @Test
    void collect_ShouldSendTokenIdempotencyKeyAndCorrelationId_WhenCalled() throws Exception {
        AtomicReference<ServiceTokenOperation> requestedOperation = new AtomicReference<>();
        start(body -> collectedWith("FEE-TXN-0001"));
        ServiceTokenProvider tokenProvider = operation -> {
            requestedOperation.set(operation);
            return validToken();
        };

        adapter(Duration.ofSeconds(2), tokenProvider).collect(REQUEST);

        Metadata headers = receivedHeaders.get();
        assertThat(requestedOperation).hasValue(ServiceTokenOperation.FEE);
        assertThat(headers.get(AUTHORIZATION)).isEqualTo("Bearer service-token");
        assertThat(headers.get(IDEMPOTENCY_HEADER)).isEqualTo(FEE_OPERATION_ID.toString());
        assertThat(headers.get(CORRELATION_HEADER)).isEqualTo(CORRELATION_ID.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "DEADLINE_EXCEEDED, TIMEOUT",
            "UNAVAILABLE, UNAVAILABLE",
            "CANCELLED, UNAVAILABLE"
    })
    void collect_ShouldReturnRetryable_WhenGrpcStatusIsTemporary(
            Status.Code code,
            FeeCollectionRetryReason reason) throws Exception {
        startError(code.toStatus());

        assertThat(adapter(Duration.ofSeconds(2)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Retryable(reason));
    }

    /**
     * A wrong token or a wrong request must not close the application. Only DECLINED does.
     */
    @ParameterizedTest
    @EnumSource(
            value = Status.Code.class,
            names = {"OK", "DEADLINE_EXCEEDED", "UNAVAILABLE", "CANCELLED"},
            mode = EnumSource.Mode.EXCLUDE)
    void collect_ShouldReturnUnexpectedStatus_WhenGrpcStatusIsNotKnown(Status.Code code)
            throws Exception {
        startError(code.toStatus());

        assertThat(adapter(Duration.ofSeconds(2)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Retryable(
                        FeeCollectionRetryReason.UNEXPECTED_STATUS));
    }

    @Test
    void collect_ShouldReturnTimeout_WhenCallPassesTheDeadline() throws Exception {
        startService(new FeePostingServiceGrpc.FeePostingServiceImplBase() {
            @Override
            public void collectFee(
                    CollectFeeRequest request,
                    StreamObserver<CollectFeeResponse> observer) {
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        assertThat(adapter(Duration.ofMillis(50)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Retryable(FeeCollectionRetryReason.TIMEOUT));
    }

    @ParameterizedTest
    @MethodSource("invalidResponses")
    void collect_ShouldReturnInvalidResponse_WhenResponseIsBroken(CollectFeeResponse response)
            throws Exception {
        start(body -> response);

        assertThat(adapter(Duration.ofSeconds(2)).collect(REQUEST))
                .isEqualTo(new FeeCollectionResult.Retryable(
                        FeeCollectionRetryReason.INVALID_RESPONSE));
    }

    @Test
    void collect_ShouldNotCallFeeSystem_WhenServiceTokenIsUnavailable() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        start(body -> {
            calls.incrementAndGet();
            return collectedWith("FEE-TXN-0001");
        });
        ServiceTokenProvider unavailable = operation -> {
            throw new ServiceTokenUnavailableException("Token failure for a test");
        };

        FeeCollectionResult result = adapter(Duration.ofSeconds(2), unavailable).collect(REQUEST);

        assertThat(result).isEqualTo(
                new FeeCollectionResult.Retryable(FeeCollectionRetryReason.TOKEN_UNAVAILABLE));
        assertThat(calls).hasValue(0);
    }

    static Stream<CollectFeeResponse> invalidResponses() {
        return Stream.of(
                CollectFeeResponse.getDefaultInstance(),
                collectedWith(""),
                collectedWith("x".repeat(65)),
                CollectFeeResponse.newBuilder().setOutcomeValue(99).build());
    }

    private static CollectFeeResponse collectedWith(String reference) {
        return CollectFeeResponse.newBuilder()
                .setOutcome(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED)
                .setTransactionReference(reference)
                .build();
    }

    private void start(Function<CollectFeeRequest, CollectFeeResponse> responder)
            throws IOException {
        startService(new FeePostingServiceGrpc.FeePostingServiceImplBase() {
            @Override
            public void collectFee(
                    CollectFeeRequest request,
                    StreamObserver<CollectFeeResponse> observer) {
                observer.onNext(responder.apply(request));
                observer.onCompleted();
            }
        });
    }

    private void startError(Status status) throws IOException {
        startService(new FeePostingServiceGrpc.FeePostingServiceImplBase() {
            @Override
            public void collectFee(
                    CollectFeeRequest request,
                    StreamObserver<CollectFeeResponse> observer) {
                observer.onError(status.asRuntimeException());
            }
        });
    }

    private void startService(BindableService service) throws IOException {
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
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .intercept(recorder)
                .addService(service)
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    private SimulatorFeeCollectionAdapter adapter(Duration deadline) {
        return adapter(deadline, operation -> validToken());
    }

    private SimulatorFeeCollectionAdapter adapter(
            Duration deadline,
            ServiceTokenProvider tokenProvider) {
        return new SimulatorFeeCollectionAdapter(
                channel,
                tokenProvider,
                new DisbursementProviderProperties(
                        deadline,
                        Duration.ofMillis(500),
                        Duration.ofSeconds(2)));
    }

    private static ServiceToken validToken() {
        return new ServiceToken("service-token", "Bearer", Instant.parse("2026-08-07T01:00:00Z"));
    }
}
