package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.underwriting.adapter.out.simulator.rule.v1.*;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingDecision;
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
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Verifies gRPC Rule Evaluation Adapter mapping, deadline timeouts,
 * metadata header propagation, and error classification using an in-process gRPC server.
 */
class SimulatorRuleEvaluationAdapterTest {

    private Server server;
    private ManagedChannel channel;

    /**
     * Shuts down the in-process gRPC channel and server after each test execution.
     */
    @AfterEach
    void stopGrpc() throws Exception {
        if (channel != null) {
            channel.shutdownNow();
        }
        if (server != null) {
            server.shutdownNow();
        }
    }

    /**
     * Verifies that a valid gRPC approval response with exact requested amount
     * is correctly mapped to an approved {@link UnderwritingDecision}.
     */
    @Test
    void evaluate_ShouldApproveExactAmount_WhenRuleResponseIsValid() throws Exception {
        start(request -> EvaluateDecisionResponse.newBuilder()
                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                .setDecision(DecisionCode.DECISION_CODE_APPROVE)
                .setApprovedAmount(request.getRequestedAmount())
                .build());

        UnderwritingDecision result = adapter(Duration.ofSeconds(2)).evaluate(facts());

        assertThat(result).isEqualTo(UnderwritingDecision.approve(50_000_000L));
    }

    /**
     * Verifies that a gRPC rejection response without an approved amount
     * is correctly mapped to a rejected {@link UnderwritingDecision}.
     */
    @Test
    void evaluate_ShouldRejectWithoutAmount_WhenRuleRejects() throws Exception {
        start(request -> EvaluateDecisionResponse.newBuilder()
                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                .setDecision(DecisionCode.DECISION_CODE_REJECT)
                .build());

        assertThat(adapter(Duration.ofSeconds(2)).evaluate(facts()))
                .isEqualTo(UnderwritingDecision.reject());
    }

    /**
     * Verifies that if the approved amount returned by the rule engine exceeds the requested amount,
     * Soft ACL safely downgrades the decision to {@link UnderwritingDecision#manualReview()}.
     */
    @Test
    void evaluate_ShouldUseManualReview_WhenApprovalAmountExceedsRequest() throws Exception {
        start(request -> EvaluateDecisionResponse.newBuilder()
                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                .setDecision(DecisionCode.DECISION_CODE_APPROVE)
                .setApprovedAmount(request.getRequestedAmount().toBuilder()
                        .setAmount(60_000_000L)
                        .build())
                .build());

        assertThat(adapter(Duration.ofSeconds(2)).evaluate(facts()))
                .isEqualTo(UnderwritingDecision.manualReview());
    }

    /**
     * Verifies that a gRPC PERMISSION_DENIED status is translated into an operational exception
     * with PROVIDER_AUTHENTICATION_FAILED error code.
     */
    @Test
    void evaluate_ShouldThrowOperationalFailure_WhenRuleRejectsAuthentication()
            throws Exception {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(new DecisionRuleServiceGrpc.DecisionRuleServiceImplBase() {
                    @Override
                    public void evaluate(
                            EvaluateDecisionRequest request,
                            StreamObserver<EvaluateDecisionResponse> observer) {
                        observer.onError(Status.PERMISSION_DENIED.asRuntimeException());
                    }
                })
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();

        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2)).evaluate(facts()))
                .isInstanceOfSatisfying(
                        UnderwritingProviderOperationalException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(
                                UnderwritingProviderErrorCode.PROVIDER_AUTHENTICATION_FAILED));
    }

    /**
     * Verifies that when a gRPC call exceeds its configured deadline timeout (e.g., 50ms deadline vs 150ms delay),
     * the adapter gracefully translates DEADLINE_EXCEEDED into {@link UnderwritingDecision#manualReview()}.
     */
    @Test
    void evaluate_ShouldMapManualReview_WhenGrpcCallTimesOut() throws Exception {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(new DecisionRuleServiceGrpc.DecisionRuleServiceImplBase() {
                    @Override
                    public void evaluate(
                            EvaluateDecisionRequest request,
                            StreamObserver<EvaluateDecisionResponse> observer) {
                        try {
                            Thread.sleep(150);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                        }
                        observer.onNext(EvaluateDecisionResponse.newBuilder().build());
                        observer.onCompleted();
                    }
                })
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();

        UnderwritingDecision result = adapter(Duration.ofMillis(50)).evaluate(facts());

        assertThat(result).isEqualTo(UnderwritingDecision.manualReview());
    }

    /**
     * Verifies the gRPC Wire Contract metadata by intercepting incoming headers
     * and asserting that 'authorization' and 'x-correlation-id' are correctly transmitted.
     */
    @Test
    void evaluate_ShouldPassAuthorizationAndCorrelationHeaders_WhenCallingRuleService() throws Exception {
        AtomicReference<String> authHeader = new AtomicReference<>();
        AtomicReference<String> correlationHeader = new AtomicReference<>();

        ServerInterceptor interceptor = new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call,
                    Metadata headers,
                    ServerCallHandler<ReqT, RespT> next) {
                authHeader.set(headers.get(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER)));
                correlationHeader.set(headers.get(Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER)));
                return next.startCall(call, headers);
            }
        };

        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .intercept(interceptor)
                .addService(new DecisionRuleServiceGrpc.DecisionRuleServiceImplBase() {
                    @Override
                    public void evaluate(
                            EvaluateDecisionRequest request,
                            StreamObserver<EvaluateDecisionResponse> observer) {
                        observer.onNext(EvaluateDecisionResponse.newBuilder()
                                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                                .setDecision(DecisionCode.DECISION_CODE_APPROVE)
                                .setApprovedAmount(request.getRequestedAmount())
                                .build());
                        observer.onCompleted();
                    }
                })
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();

        adapter(Duration.ofSeconds(2)).evaluate(facts());

        assertThat(authHeader.get()).isEqualTo("Bearer service-token");
        assertThat(correlationHeader.get()).isEqualTo("11111111-1111-4111-8111-111111111111");
    }

    /**
     * Helper method to start an in-process gRPC server with a responder lambda.
     *
     * @param responder function mapping an incoming request to a gRPC response
     */
    private void start(Function<EvaluateDecisionRequest, EvaluateDecisionResponse> responder)
            throws Exception {
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(new DecisionRuleServiceGrpc.DecisionRuleServiceImplBase() {
                    @Override
                    public void evaluate(
                            EvaluateDecisionRequest request,
                            StreamObserver<EvaluateDecisionResponse> observer) {
                        observer.onNext(responder.apply(request));
                        observer.onCompleted();
                    }
                })
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
    }

    /**
     * Instantiates the rule evaluation adapter configured with the in-process channel and specified deadline.
     *
     * @param deadline gRPC call deadline duration
     * @return configured SimulatorRuleEvaluationAdapter instance
     */
    private SimulatorRuleEvaluationAdapter adapter(Duration deadline) {
        ServiceTokenProvider tokenProvider = operation -> new ServiceToken(
                "service-token",
                "Bearer",
                Instant.parse("2026-08-07T01:00:00Z"));
        return new SimulatorRuleEvaluationAdapter(
                channel,
                tokenProvider,
                new UnderwritingProviderProperties(
                        Duration.ofMillis(500),
                        Duration.ofSeconds(2),
                        deadline));
    }

    /**
     * Creates a deterministic test facts instance for underwriting decision evaluation.
     *
     * @return initialized UnderwritingRuleFacts instance
     */
    private static UnderwritingRuleFacts facts() {
        UnderwritingProviderContext context = new UnderwritingProviderContext(
                UUID.fromString("8bc1ad37-a0b4-46b1-a719-3864d55f406a"),
                UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18"),
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "CIF000001");
        return new UnderwritingRuleFacts(
                context,
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                "VND",
                24,
                AmlAssessment.CLEAR,
                CreditAssessment.ACCEPTABLE,
                IdentityAssessment.VERIFIED);
    }
}

