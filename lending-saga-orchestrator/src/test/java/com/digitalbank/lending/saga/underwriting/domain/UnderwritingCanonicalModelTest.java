package com.digitalbank.lending.saga.underwriting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link UnderwritingDecision} canonical domain invariants.
 *
 * <p>Protects amount presence rules and structural integrity independently
 * from external provider transport protocols (REST/gRPC).</p>
 */
class UnderwritingCanonicalModelTest {

    /**
     * Verifies that an approval decision retains the specified positive amount.
     */
    @Test
    void approve_ShouldKeepAmount_WhenAmountIsPositive() {
        UnderwritingDecision decision = UnderwritingDecision.approve(50_000_000L);

        assertThat(decision.type()).isEqualTo(UnderwritingDecision.Type.APPROVE);
        assertThat(decision.approvedAmount()).isEqualTo(50_000_000L);
    }

    /**
     * Verifies that a rejection decision contains no approved amount.
     */
    @Test
    void reject_ShouldHaveNoAmount() {
        assertThat(UnderwritingDecision.reject().approvedAmount()).isNull();
    }

    /**
     * Verifies that attempting to construct a non-approval decision with an amount
     * violates domain invariants and throws an exception.
     */
    @Test
    void decision_ShouldRejectAmount_WhenTypeIsNotApproval() {
        assertThatThrownBy(() -> new UnderwritingDecision(
                UnderwritingDecision.Type.REJECT,
                50_000_000L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("approvedAmount is only allowed for approval");
    }

    /**
     * Verifies that UnderwritingExecutionStatus contains strictly the official canonical states
     * defined for the VS-05 underwriting lifecycle, preventing unplanned technical state creep.
     */
    @Test
    void executionStatus_ShouldContainOnlyOfficialValues() {
        assertThat(UnderwritingExecutionStatus.values()).containsExactly(
                UnderwritingExecutionStatus.READY,
                UnderwritingExecutionStatus.PROCESSING,
                UnderwritingExecutionStatus.COMPLETED,
                UnderwritingExecutionStatus.OPERATIONAL_FAILED);
    }

    /**
     * Verifies that UnderwritingStep contains strictly the official sequential steps in the exact
     * pipeline order (AML -> CIC -> EKYC -> RULE -> COMPLETED), preventing order alteration or unplanned steps.
     */
    @Test
    void underwritingStep_ShouldContainOnlyOfficialOrderedValues() {
        assertThat(UnderwritingStep.values()).containsExactly(
                UnderwritingStep.AML,
                UnderwritingStep.CIC,
                UnderwritingStep.EKYC,
                UnderwritingStep.RULE,
                UnderwritingStep.COMPLETED);
    }


}

