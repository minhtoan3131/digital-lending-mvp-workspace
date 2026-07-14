package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.DashboardResult;
import java.time.Instant;

/** Public response contract for GET /api/v1/dashboard. */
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

    public record Greeting(String text, String sourceStatus) {
    }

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
