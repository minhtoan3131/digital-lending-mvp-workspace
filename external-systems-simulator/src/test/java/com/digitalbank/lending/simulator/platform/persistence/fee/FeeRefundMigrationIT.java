package com.digitalbank.lending.simulator.platform.persistence.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcomeTestData;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Checks that V9 protects refund uniqueness and rejects invalid stored data. */
class FeeRefundMigrationIT extends AbstractSimulatorSpringBootIT {

    @Autowired
    private FeeOperationOutcomeWriter feeWriter;

    @Test
    void migration_ShouldBeRecordedAndAcceptValidRefund() {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history
                WHERE script = 'V9__create_simulator_fee_refund.sql' AND success = true
                """, Integer.class)).isEqualTo(1);
        FeeOperationOutcome fee = recordedFee();

        assertThat(insert(UUID.randomUUID(), fee.feeOperationId(), "REFUND-1",
                fee.feeAmount(), "VND")).isEqualTo(1);
    }

    @Test
    void database_ShouldRejectDuplicateRefundIdAndDuplicateFeeId() {
        FeeOperationOutcome first = recordedFee();
        FeeOperationOutcome second = recordedFee();
        UUID refundId = UUID.randomUUID();
        insert(refundId, first.feeOperationId(), "REFUND-1", first.feeAmount(), "VND");

        assertThatThrownBy(() -> insert(
                refundId, second.feeOperationId(), "REFUND-2", second.feeAmount(), "VND"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("pk_simulator_fee_refund");
        assertThatThrownBy(() -> insert(
                UUID.randomUUID(), first.feeOperationId(), "REFUND-2", first.feeAmount(), "VND"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_simulator_fee_refund_fee_operation");
    }

    @Test
    void database_ShouldRejectRefundWithoutOriginalFee() {
        assertThatThrownBy(() -> insert(UUID.randomUUID(), UUID.randomUUID(), "REFUND-1", 1, "VND"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_simulator_fee_refund_fee_operation");
    }

    @ParameterizedTest
    @MethodSource("invalidRefunds")
    void database_ShouldRejectInvalidRefundData(
            String reference, long amount, String currency, String constraint) {
        FeeOperationOutcome fee = recordedFee();

        assertThatThrownBy(() -> insert(
                UUID.randomUUID(), fee.feeOperationId(), reference, amount, currency))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    private static Stream<Arguments> invalidRefunds() {
        return Stream.of(
                arguments("REFUND-1", 0L, "VND", "ck_simulator_fee_refund_amount"),
                arguments("REFUND-1", -1L, "VND", "ck_simulator_fee_refund_amount"),
                arguments("REFUND-1", 1L, "USD", "ck_simulator_fee_refund_currency"),
                arguments(" \t", 1L, "VND", "ck_simulator_fee_refund_reference"));
    }

    private FeeOperationOutcome recordedFee() {
        return feeWriter.record(
                FeeOperationOutcomeTestData.collected(UUID.randomUUID()), UUID.randomUUID());
    }

    private int insert(UUID refundId, UUID feeId, String reference, long amount, String currency) {
        return jdbcTemplate.update("""
                INSERT INTO simulator_fee_refund
                    (refund_operation_id, fee_operation_id, application_reference,
                     refund_reference, refund_amount, currency, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, refundId, feeId, UUID.randomUUID(),
                reference, amount, currency);
    }
}
