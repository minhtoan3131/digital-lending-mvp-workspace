package com.digitalbank.lending.simulator.platform.persistence.fee;

import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.fee.FeeRefundCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records one full refund per collected fee and commits it with its journal entry.
 * The database chooses the winner if refunds race. A repeat of the winning operation ID
 * returns the stored reference. A different operation ID cannot refund the fee again.
 */
@Service
public class FeeRefundOutcomeWriter {

    public static final String CALL_NAME = "FEE_REFUND";

    public sealed interface Result permits Refunded, Rejected {
    }

    public record Refunded(String reference) implements Result {
    }

    public enum Rejected implements Result {
        NOT_COLLECTED,
        REQUEST_MISMATCH,
        ALREADY_REFUNDED
    }

    private final FeeRefundStore refunds;
    private final FeeOperationStore fees;
    private final SimulatorCallJournalWriter journalWriter;
    private final Clock clock;

    FeeRefundOutcomeWriter(
            FeeRefundStore refunds, FeeOperationStore fees,
            SimulatorCallJournalWriter journalWriter, Clock clock) {
        this.refunds = refunds;
        this.fees = fees;
        this.journalWriter = journalWriter;
        this.clock = clock;
    }

    @Transactional
    public Result record(FeeRefundCommand command, UUID correlationId) {
        UUID refundId = command.refundOperationId();
        Optional<String> stored = refunds.findReference(refundId);
        if (stored.isPresent()) {
            return replay(refundId, correlationId, stored.get());
        }

        Optional<FeeOperationOutcome> collected = fees
                .findByFeeOperationId(command.feeOperationId())
                .filter(fee -> fee.outcome() == FeeOperationOutcome.Outcome.COLLECTED);
        if (collected.isEmpty()) {
            return Rejected.NOT_COLLECTED;
        }
        FeeOperationOutcome fee = collected.get();
        if (fee.feeAmount() != command.amount()
                || !fee.applicationReference().equals(command.applicationReference())) {
            return Rejected.REQUEST_MISMATCH;
        }

        String reference = UUID.randomUUID().toString();
        if (refunds.insertIfAbsent(command, reference, clock.instant())) {
            journal(refundId, correlationId, "SUCCESS", "Fee was refunded");
            return new Refunded(reference);
        }

        Optional<String> winner = refunds.findReference(refundId);
        if (winner.isPresent()) {
            return replay(refundId, correlationId, winner.get());
        }
        return Rejected.ALREADY_REFUNDED;
    }

    private Refunded replay(UUID refundId, UUID correlationId, String reference) {
        journal(refundId, correlationId, "REPLAYED", "Stored refund was returned");
        return new Refunded(reference);
    }

    private void journal(UUID refundId, UUID correlationId, String status, String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                CALL_NAME, correlationId, refundId.toString(), status, detail));
    }
}
