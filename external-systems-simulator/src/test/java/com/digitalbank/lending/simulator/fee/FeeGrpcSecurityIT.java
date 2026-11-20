package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.rule.v1.DecisionRuleServiceGrpc;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionRequest;
import io.grpc.Status;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Protects the rule that each gRPC service accepts only its own scope.
 */
class FeeGrpcSecurityIT extends AbstractFeeGrpcIT {

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenTokenIsMissing() {
        assertStatus(
                () -> feeStub(null, CORRELATION_ID, FEE_OPERATION_ID).collectFee(validRequest()),
                Status.Code.UNAUTHENTICATED);

        assertThat(journalCount()).isZero();
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenTokenIsInvalid() {
        assertStatus(
                () -> feeStub("invalid-token", CORRELATION_ID, FEE_OPERATION_ID)
                        .collectFee(validRequest()),
                Status.Code.UNAUTHENTICATED);

        assertThat(journalCount()).isZero();
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenTokenHasRuleScope() {
        assertStatus(
                () -> feeStub("saga-rule-token", CORRELATION_ID, FEE_OPERATION_ID)
                        .collectFee(validRequest()),
                Status.Code.PERMISSION_DENIED);

        assertThat(journalCount()).isZero();
        assertThat(feeOperationCount()).isZero();
    }

    @Test
    void evaluate_ShouldRejectWithoutJournal_WhenTokenHasFeeScope() {
        var ruleStub = DecisionRuleServiceGrpc
                .newBlockingStub(channelWith(metadata(FEE_TOKEN, CORRELATION_ID, null)))
                .withDeadlineAfter(2, TimeUnit.SECONDS);

        assertStatus(
                () -> ruleStub.evaluate(EvaluateDecisionRequest.getDefaultInstance()),
                Status.Code.PERMISSION_DENIED);

        assertThat(journalCount()).isZero();
    }
}
