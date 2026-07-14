package com.digitalbank.lending.bff.dashboard.application;

import java.time.Instant;

/** Result of the Dashboard application use case. */
public record DashboardResult(
        Greeting greeting,
        Account account,
        String correlationId,
        Instant timestamp
) {
    public record Greeting(String text, SourceStatus sourceStatus) {
    }

    public record Account(
            String accountId,
            BalanceStatus balanceStatus,
            Long availableBalance,
            String currency
    ) {
    }

    public enum SourceStatus {
        AVAILABLE,
        FALLBACK
    }

    public enum BalanceStatus {
        AVAILABLE,
        UNAVAILABLE
    }
}
