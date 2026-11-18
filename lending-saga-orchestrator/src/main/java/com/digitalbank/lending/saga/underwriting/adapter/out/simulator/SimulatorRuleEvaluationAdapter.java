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
 * Calls the Rule Engine simulator over gRPC.
 *
 * <p>It converts rule facts to protobuf, adds the service token and correlation metadata, sets an
 * RPC deadline, and maps responses and errors to canonical decisions (soft ACL).</p>
 */
@Component
public final class SimulatorRuleEvaluationAdapter implements EvaluateUnderwritingRulePort {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;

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
     * @throws UnderwritingProviderOperationalException if the service token or client configuration
     *     fails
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

    private static UnderwritingDecision map(
            EvaluateDecisionResponse response,
            String operationReference,
            long requestedAmount) {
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
     * Checks the approved amount limits, currency and integrity.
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

