package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.DashboardResult;
import java.time.Instant;

/**
 * Public response contract for {@code GET /api/v1/dashboard}.
 *
 * <p>This type is built from the application result. It does not expose CRM
 * or Core Balance wire models to the Client.
 *
 * @param data the Dashboard data shown to the customer
 * @param meta the request metadata returned to the Client
 */
public record DashboardResponse(Data data, Meta meta) {

    /**
     * Maps an application result to the public HTTP response.
     *
     * @param result the Dashboard application result
     * @return the public Dashboard response
     */
    static DashboardResponse from(DashboardResult result) {
        return new DashboardResponse(
                new Data(
                        new Greeting(
                                result.greeting().text(),
                                result.greeting().sourceStatus().name()
                        ),
                        new Account(
                                result.account().accountId(),
                                result.account().balanceStatus().name(),
                                result.account().availableBalance(),
                                result.account().currency()
                        )
                ),
                new Meta(result.correlationId(), result.timestamp())
        );
    }

    /**
     * Groups the customer greeting and account data.
     *
     * @param greeting the greeting shown to the customer
     * @param account the account balance summary
     */
    public record Data(Greeting greeting, Account account) {
    }

    /**
     * Describes the greeting and whether CRM data was available.
     *
     * @param text the greeting text
     * @param sourceStatus {@code AVAILABLE} or {@code FALLBACK}
     */
    public record Greeting(String text, String sourceStatus) {
    }

    /**
     * Describes the account balance shown on the Dashboard.
     *
     * @param accountId the customer account reference
     * @param balanceStatus the balance availability status
     * @param availableBalance the available balance, or {@code null} when unavailable
     * @param currency the alphabetic currency code, or {@code null} when unavailable
     */
    public record Account(
            String accountId,
            String balanceStatus,
            Long availableBalance,
            String currency
    ) {
    }

    /**
     * Contains metadata used to trace the request.
     *
     * @param correlationId the correlation ID used for this request
     * @param timestamp the time captured by the application request context
     */
    public record Meta(String correlationId, Instant timestamp) {
    }
}
