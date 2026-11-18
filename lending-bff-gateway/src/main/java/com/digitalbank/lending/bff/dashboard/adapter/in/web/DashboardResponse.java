package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.DashboardResult;
import java.time.Instant;

/**
 * Public response of {@code GET /api/v1/dashboard}. It hides the CRM and Core Balance wire models.
 */
public record DashboardResponse(Data data, Meta meta) {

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

    public record Data(Greeting greeting, Account account) {
    }

    /**
     * {@code sourceStatus} is {@code AVAILABLE} or {@code FALLBACK}.
     */
    public record Greeting(String text, String sourceStatus) {
    }

    /**
     * {@code availableBalance} is {@code null} when the balance is unavailable. {@code currency} is
     * always {@code VND}.
     */
    public record Account(
            String accountId,
            String balanceStatus,
            Long availableBalance,
            String currency
    ) {
    }

    public record Meta(String correlationId, Instant timestamp) {
    }
}
