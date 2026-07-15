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
     * @param accountId the account reference
     * @param balanceStatus the availability status
     * @param availableBalance the available balance, or {@code null} when unavailable
     * @param currency the alphabetic currency code, or {@code null} when unavailable
     */
    public record Account(
            String accountId,
            BalanceStatus balanceStatus,
            Long availableBalance,
            String currency
    ) {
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
