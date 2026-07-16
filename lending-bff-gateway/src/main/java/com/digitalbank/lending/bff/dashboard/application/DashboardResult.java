package com.digitalbank.lending.bff.dashboard.application;

import java.time.Instant;

/**
 * Result returned by the Dashboard application use case.
 *
 * <p>This is an application model. It is independent from Client and provider
 * wire contracts.
 *
 * @param greeting      the greeting selected by the application
 * @param account       the account balance summary
 * @param correlationId the correlation ID for the request
 * @param timestamp     the request time
 */
public record DashboardResult(
        Greeting greeting,
        Account account,
        String correlationId,
        Instant timestamp
) {

    /**
     * Greeting selected from CRM data or the fallback policy.
     *
     * @param text the greeting text
     * @param sourceStatus the source status of the greeting
     */
    public record Greeting(String text, SourceStatus sourceStatus) {
    }

    /**
     * Account summary selected from Core Balance data.
     *
     * @param accountId the verified customer account reference
     * @param balanceStatus the availability status
     * @param availableBalance the confirmed balance, or {@code null} when unavailable
     * @param currency the alphabetic currency code, always {@code VND}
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


    /**
     * Shows whether the greeting came from CRM or the fallback policy.
     */
    public enum SourceStatus {
        AVAILABLE,
        FALLBACK
    }

    /**
     * Shows whether account balance data is available.
     */
    public enum BalanceStatus {
        AVAILABLE,
        UNAVAILABLE
    }
}
