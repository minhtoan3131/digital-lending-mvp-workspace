package com.digitalbank.lending.simulator.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.digitalbank.lending.simulator.platform.grpc.SimulatorGrpcServer;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcSecurityHeaders;
import com.digitalbank.lending.simulator.rule.v1.AmlOutcome;
import com.digitalbank.lending.simulator.rule.v1.CreditOutcome;
import com.digitalbank.lending.simulator.rule.v1.DecisionCode;
import com.digitalbank.lending.simulator.rule.v1.DecisionRuleServiceGrpc;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionRequest;
import com.digitalbank.lending.simulator.rule.v1.IdentityOutcome;
import com.digitalbank.lending.simulator.rule.v1.Money;
import io.grpc.ClientInterceptors;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.google.protobuf.Empty;
import io.grpc.CallOptions;
import io.grpc.MethodDescriptor;
import io.grpc.protobuf.ProtoUtils;
import io.grpc.stub.ClientCalls;

/**
 * Verifies Rule Engine transport, security, fixture, and journal behavior.
 */
class RuleGrpcProviderIT extends AbstractSimulatorSpringBootIT {

    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private SimulatorGrpcServer grpcServer;

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @Autowired
    private SimulatorCallJournalService journalService;

    private ManagedChannel channel;

    @BeforeEach
    void openChannel() {
        channel = ManagedChannelBuilder
                .forAddress("127.0.0.1", grpcServer.boundPort())
                .usePlaintext()
                .build();
    }

    @AfterEach
    void closeChannel() throws InterruptedException {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void evaluate_ShouldApproveExactAmountAndRecordJournal_WhenProfileIsNone() {
        var response = stub("saga-rule-token", CORRELATION_ID).evaluate(validRequest());

        assertThat(response.getDecision()).isEqualTo(DecisionCode.DECISION_CODE_APPROVE);
        assertThat(response.hasApprovedAmount()).isTrue();
        assertThat(response.getApprovedAmount().getAmount()).isEqualTo(50_000_000L);
        assertThat(response.getApprovedAmount().getCurrency()).isEqualTo("VND");
        assertRuleJournal("SUCCESS", "BASELINE_APPROVE");
    }

    @Test
    void evaluate_ShouldRejectWithoutAmountAndRecordJournal_WhenRuleRejectIsActive() {
        faultProfileService.set("RULE_REJECT");

        var response = stub("saga-rule-token", CORRELATION_ID).evaluate(validRequest());

        assertThat(response.getDecision()).isEqualTo(DecisionCode.DECISION_CODE_REJECT);
        assertThat(response.hasApprovedAmount()).isFalse();
        assertRuleJournal("BUSINESS_REJECTED", "RULE_REJECT");
    }

    @Test
    void evaluate_ShouldRestoreApproveBaseline_WhenProfileIsReset() {
        faultProfileService.set("RULE_REJECT");
        faultProfileService.reset();

        var response = stub("saga-rule-token", CORRELATION_ID).evaluate(validRequest());

        assertThat(response.getDecision()).isEqualTo(DecisionCode.DECISION_CODE_APPROVE);
        assertThat(response.hasApprovedAmount()).isTrue();
        assertRuleJournal("SUCCESS", "BASELINE_APPROVE");
    }

    @Test
    void evaluate_ShouldRejectInvalidRequestWithoutJournal() {
        EvaluateDecisionRequest invalid = validRequest().toBuilder().setTermMonths(0).build();

        assertStatus(
                () -> stub("saga-rule-token", CORRELATION_ID).evaluate(invalid),
                Status.Code.INVALID_ARGUMENT
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    @Test
    void evaluate_ShouldRejectMissingTokenWithoutJournal() {
        assertStatus(
                () -> stub(null, CORRELATION_ID).evaluate(validRequest()),
                Status.Code.UNAUTHENTICATED
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    @Test
    void evaluate_ShouldRejectInvalidTokenWithoutJournal() {
        assertStatus(
                () -> stub("invalid-token", CORRELATION_ID).evaluate(validRequest()),
                Status.Code.UNAUTHENTICATED
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    @Test
    void evaluate_ShouldRejectWrongScopeWithoutJournal() {
        assertStatus(
                () -> stub("saga-wrong-scope-token", CORRELATION_ID).evaluate(validRequest()),
                Status.Code.PERMISSION_DENIED
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    @Test
    void evaluate_ShouldRejectWrongCallerWithoutJournal() {
        assertStatus(
                () -> stub("bff-rule-token", CORRELATION_ID).evaluate(validRequest()),
                Status.Code.PERMISSION_DENIED
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    @Test
    void evaluate_ShouldRejectInvalidCorrelationWithoutJournal() {
        assertStatus(
                () -> stub("saga-rule-token", "invalid").evaluate(validRequest()),
                Status.Code.INVALID_ARGUMENT
        );
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that a request carrying a token with an invalid audience is rejected
     * with gRPC status UNAUTHENTICATED and does not record a call journal entry.
     */
    @Test
    void evaluate_ShouldRejectWrongAudienceWithoutJournal() {
        assertStatus(
                () -> stub("wrong-audience-token", CORRELATION_ID).evaluate(validRequest()),
                Status.Code.UNAUTHENTICATED);
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that a request carrying an expired token is rejected
     * with gRPC status UNAUTHENTICATED and leaves the call journal empty.
     */
    @Test
    void evaluate_ShouldRejectExpiredTokenWithoutJournal() {
        assertStatus(
                () -> stub("expired-token", CORRELATION_ID).evaluate(validRequest()),
                Status.Code.UNAUTHENTICATED);
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that an authenticated request missing the mandatory correlation ID metadata
     * is rejected with gRPC status INVALID_ARGUMENT and does not trigger provider execution.
     */
    @Test
    void evaluate_ShouldRejectMissingCorrelationWithoutJournal() {
        assertStatus(
                () -> stub("saga-rule-token", null).evaluate(validRequest()),
                Status.Code.INVALID_ARGUMENT);
        assertThat(journalService.listAll()).isEmpty();
    }


    /**
     * Verifies that requests targeting an unregistered or unknown gRPC service/method
     * are rejected with gRPC status UNIMPLEMENTED and do not record any business journal entries.
     */
    @Test
    void grpcServer_ShouldRejectUnmatchedServiceWithoutJournal() {
        MethodDescriptor<Empty, Empty> unknownMethod =
                MethodDescriptor.<Empty, Empty>newBuilder()
                        .setType(MethodDescriptor.MethodType.UNARY)
                        .setFullMethodName("unknown.v1.UnknownService/Call")
                        .setRequestMarshaller(ProtoUtils.marshaller(Empty.getDefaultInstance()))
                        .setResponseMarshaller(ProtoUtils.marshaller(Empty.getDefaultInstance()))
                        .build();

        assertStatus(
                () -> ClientCalls.blockingUnaryCall(
                        channel,
                        unknownMethod,
                        CallOptions.DEFAULT,
                        Empty.getDefaultInstance()),
                Status.Code.UNIMPLEMENTED);
        assertThat(journalService.listAll()).isEmpty();
    }



    /**
     * Builds a DecisionRuleService blocking stub configured with optional security
     * and correlation metadata, and enforces a bounded deadline.
     *
     * @param token the raw Bearer token string, or null to omit the Authorization header
     * @param correlationId the correlation identifier string, or null to omit the X-Correlation-ID header
     * @return a configured {@link DecisionRuleServiceGrpc.DecisionRuleServiceBlockingStub} instance
     */
    private DecisionRuleServiceGrpc.DecisionRuleServiceBlockingStub stub(
            String token,
            String correlationId) {
        Metadata metadata = new Metadata();
        if (token != null) {
            metadata.put(SimulatorGrpcSecurityHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (correlationId != null) {
            metadata.put(SimulatorGrpcSecurityHeaders.X_CORRELATION_ID, correlationId);
        }

        return DecisionRuleServiceGrpc.newBlockingStub(
                        ClientInterceptors.intercept(
                                channel,
                                MetadataUtils.newAttachHeadersInterceptor(metadata)))
                .withDeadlineAfter(2, TimeUnit.SECONDS);
    }



    private static EvaluateDecisionRequest validRequest() {
        return EvaluateDecisionRequest.newBuilder()
                .setEvaluationRequestId(
                        "UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-RULE"
                )
                .setApplicationReference("dc922f8f-e9b8-46e9-99a8-b632058a1c18")
                .setProductCode("CONSUMER_CASH_LOAN_V1")
                .setRequestedAmount(Money.newBuilder().setAmount(50_000_000L).setCurrency("VND"))
                .setTermMonths(24)
                .setAmlOutcome(AmlOutcome.AML_OUTCOME_CLEAR)
                .setCreditOutcome(CreditOutcome.CREDIT_OUTCOME_ACCEPTABLE)
                .setIdentityOutcome(IdentityOutcome.IDENTITY_OUTCOME_VERIFIED)
                .build();
    }

    private void assertRuleJournal(String resultStatus, String detail) {
        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.callName()).isEqualTo("RULE_EVALUATE");
                    assertThat(entry.correlationId())
                            .isEqualTo(UUID.fromString(CORRELATION_ID));
                    assertThat(entry.operationId())
                            .isEqualTo("UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-RULE");
                    assertThat(entry.resultStatus()).isEqualTo(resultStatus);
                    assertThat(entry.detail()).isEqualTo(detail);
                });
    }

    private static void assertStatus(Runnable call, Status.Code expectedCode) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        exception -> assertThat(exception.getStatus().getCode())
                                .isEqualTo(expectedCode)
                );
    }
}

