package com.digitalbank.lending.bff.dashboard.application;

import java.time.Instant;

/**
 * Result of the Dashboard use case. It does not depend on the client or provider wire contracts.
 */
public record DashboardResult(
        Greeting greeting,
        Account account,
        String correlationId,
        Instant timestamp
) {

    public record Greeting(String text, SourceStatus sourceStatus) {
    }

    /**
     * {@code availableBalance} is {@code null} when the balance is unavailable. {@code currency} is
     * always {@code VND}.
     */
    public record Account(
            String accountId,
            BalanceStatus balanceStatus,
            Long availableBalance,
            String currency
    ) {
        public Account {
            if (accountId == null || accountId.isBlank()) {
                throw new IllegalArgumentException("accountId must not be blank");
            }
            if (balanceStatus == null) {
                throw new IllegalArgumentException("balanceStatus must not be null");
            }
            if (!"VND".equals(currency)) {
                throw new IllegalArgumentException("currency must be VND");
            }
            if (balanceStatus == BalanceStatus.AVAILABLE
                    && (availableBalance == null || availableBalance < 0)) {
                throw new IllegalArgumentException(
                        "available balance must be non-negative when available"
                );
            }
            if (balanceStatus == BalanceStatus.UNAVAILABLE
                    && availableBalance != null) {
                throw new IllegalArgumentException(
                        "available balance must be null when unavailable"
                );
            }
        }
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
