package com.digitalbank.lending.simulator.rule;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.rule.v1.AmlOutcome;
import com.digitalbank.lending.simulator.rule.v1.CreditOutcome;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionRequest;
import com.digitalbank.lending.simulator.rule.v1.IdentityOutcome;
import com.digitalbank.lending.simulator.rule.v1.Money;
import org.junit.jupiter.api.Test;

/**
 * Protects generated Protobuf serialization and field presence behavior.
 */
class UnderwritingRuleContractTest {

    @Test
    void contract_ShouldRoundTripGoldenRequestWithoutChangingFields() throws Exception {
        EvaluateDecisionRequest expected = EvaluateDecisionRequest.newBuilder()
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

        EvaluateDecisionRequest actual =
                EvaluateDecisionRequest.parseFrom(expected.toByteArray());

        assertThat(actual).isEqualTo(expected);
        assertThat(actual.hasRequestedAmount()).isTrue();
    }
}
