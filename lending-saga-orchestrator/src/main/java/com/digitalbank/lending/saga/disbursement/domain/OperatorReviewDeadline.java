package com.digitalbank.lending.saga.disbursement.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * How long automatic work may try to reach a clear result for one disbursement ticket. The time
 * is counted from the creation of the ticket.
 *
 * <p>After the deadline, an unclear result stops automatic work and leaves the ticket for an
 * operator. A clear result is still saved after the deadline.</p>
 */
public record OperatorReviewDeadline(Duration value) {

    public OperatorReviewDeadline {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("value must be positive");
        }
    }

    public boolean hasPassed(DisbursementTransaction ticket, Instant now) {
        return !now.isBefore(ticket.createdAt().plus(value));
    }
}
