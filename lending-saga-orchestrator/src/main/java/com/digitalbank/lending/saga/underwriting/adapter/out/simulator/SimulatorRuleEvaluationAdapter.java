package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.digitalbank.lending.saga.underwriting.adapter.out.simulator.rule.v1.*;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingDecision;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Outbound gRPC adapter that calls the Rule Engine simulator service.
 *
 * Transposes domain underwriting rule facts into Protobuf request messages,
 * attaches required M2M security tokens and correlation metadata, enforces
 * RPC deadlines, and applies Anti-Corruption Layer (Soft ACL) logic to convert
 * gRPC responses and exceptions into canonical domain decisions.
 */
@Component
public final class SimulatorRuleEvaluationAdapter implements EvaluateUnderwritingRulePort {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;

    // gRPC metadata keys must strictly use lowercase ASCII strings per HTTP/2 header spec.
    private static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of(
            "authorization",
            Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> CORRELATION_ID = Metadata.Key.of(
            "x-correlation-id",
            Metadata.ASCII_STRING_MARSHALLER);

    private final Channel channel;
    private final ServiceTokenProvider tokenProvider;
    private final UnderwritingProviderProperties properties;

    public SimulatorRuleEvaluationAdapter(
            @Qualifier("underwritingRuleChannel") Channel channel,
            ServiceTokenProvider tokenProvider,
            UnderwritingProviderProperties properties) {
        this.channel = channel;
        this.tokenProvider = tokenProvider;
        this.properties = properties;
    }

    /**
     * Evaluates underwriting facts against the Rule Engine service over gRPC.
     *
     * @param facts canonical underwriting rule facts containing application context
     * @return canonical underwriting decision
     * @throws UnderwritingProviderOperationalException if M2M token or client configuration fails
     */
    @Override
    public UnderwritingDecision evaluate(UnderwritingRuleFacts facts) {
        ServiceToken token;
        try {
            token = tokenProvider.getToken(ServiceTokenOperation.RULE);
        } catch (ServiceTokenUnavailableException exception) {
            throw operational(
                    UnderwritingProviderErrorCode.SERVICE_TOKEN_UNAVAILABLE,
                    exception);
        }

        String operationReference = StableProviderOperationReference.forStep(
                facts.context().underwritingExecutionId(),
                "RULE");
        Metadata metadata = new Metadata();
        metadata.put(AUTHORIZATION, token.authorizationHeaderValue());
        metadata.put(CORRELATION_ID, facts.context().correlationId().toString());

        // Attach headers via interceptor and enforce deadline per individual RPC call
        DecisionRuleServiceGrpc.DecisionRuleServiceBlockingStub stub =
                DecisionRuleServiceGrpc.newBlockingStub(channel)
                        .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata))
                        .withDeadlineAfter(properties.grpcDeadline().toMillis(), MILLISECONDS);

        try {
            EvaluateDecisionResponse response = stub.evaluate(request(facts, operationReference));
            return map(response, operationReference, facts.requestedAmount());
        } catch (StatusRuntimeException exception) {
            return classify(exception);
        } catch (IllegalArgumentException exception) {
            throw operational(
                    UnderwritingProviderErrorCode.PROVIDER_CLIENT_FAILURE,
                    exception);
        }
    }

    /**
     * Constructs the gRPC request Protobuf message from canonical rule facts.
     */
    private static EvaluateDecisionRequest request(
            UnderwritingRuleFacts facts,
            String operationReference) {
        return EvaluateDecisionRequest.newBuilder()
                .setEvaluationRequestId(operationReference)
                .setApplicationReference(facts.context().loanApplicationId().toString())
                .setProductCode(facts.productCode())
                .setRequestedAmount(Money.newBuilder()
                        .setAmount(facts.requestedAmount())
                        .setCurrency(facts.currency())
                        .build())
                .setTermMonths(facts.termMonths())
                .setAmlOutcome(AmlOutcome.AML_OUTCOME_CLEAR)
                .setCreditOutcome(CreditOutcome.CREDIT_OUTCOME_ACCEPTABLE)
                .setIdentityOutcome(IdentityOutcome.IDENTITY_OUTCOME_VERIFIED)
                .build();
    }

    /**
     * Maps the Protobuf response to a canonical domain decision via Soft ACL.
     */
    private static UnderwritingDecision map(
            EvaluateDecisionResponse response,
            String operationReference,
            long requestedAmount) {
        // Guard against unexpected unknown fields or mismatched decision references
        if (!response.getUnknownFields().asMap().isEmpty()
                || !("RULE-" + operationReference).equals(response.getDecisionReference())) {
            return UnderwritingDecision.manualReview();
        }

        return switch (response.getDecision()) {
            case DECISION_CODE_APPROVE -> mapApproval(response, requestedAmount);
            case DECISION_CODE_REJECT -> response.hasApprovedAmount()
                    ? UnderwritingDecision.manualReview()
                    : UnderwritingDecision.reject();
            case DECISION_CODE_MANUAL_REVIEW -> UnderwritingDecision.manualReview();
            case DECISION_CODE_UNSPECIFIED, UNRECOGNIZED ->
                    UnderwritingDecision.manualReview();
        };
    }

    /**
     * Validates approval amount limits, currency, and integrity before returning approval.
     */
    private static UnderwritingDecision mapApproval(
            EvaluateDecisionResponse response,
            long requestedAmount) {
        if (!response.hasApprovedAmount()) {
            return UnderwritingDecision.manualReview();
        }
        Money amount = response.getApprovedAmount();
        boolean valid = amount.getUnknownFields().asMap().isEmpty()
                && "VND".equals(amount.getCurrency())
                && amount.getAmount() >= MIN_AMOUNT
                && amount.getAmount() <= MAX_AMOUNT
                && amount.getAmount() <= requestedAmount;
        return valid
                ? UnderwritingDecision.approve(amount.getAmount())
                : UnderwritingDecision.manualReview();
    }

    /**
     * Classifies gRPC status exceptions into canonical domain decisions or operational errors.
     */
    private static UnderwritingDecision classify(StatusRuntimeException exception) {
        Status.Code code = exception.getStatus().getCode();
        return switch (code) {
            case DEADLINE_EXCEEDED, UNAVAILABLE, INTERNAL, UNKNOWN, DATA_LOSS,
                 RESOURCE_EXHAUSTED -> UnderwritingDecision.manualReview();
            case UNAUTHENTICATED, PERMISSION_DENIED -> throw operational(
                    UnderwritingProviderErrorCode.PROVIDER_AUTHENTICATION_FAILED,
                    exception);
            case INVALID_ARGUMENT, FAILED_PRECONDITION, OUT_OF_RANGE -> throw operational(
                    UnderwritingProviderErrorCode.PROVIDER_REQUEST_REJECTED,
                    exception);
            default -> throw operational(
                    UnderwritingProviderErrorCode.PROVIDER_CLIENT_FAILURE,
                    exception);
        };
    }

    private static UnderwritingProviderOperationalException operational(
            UnderwritingProviderErrorCode code,
            Throwable cause) {
        return new UnderwritingProviderOperationalException(code, cause);
    }
}

