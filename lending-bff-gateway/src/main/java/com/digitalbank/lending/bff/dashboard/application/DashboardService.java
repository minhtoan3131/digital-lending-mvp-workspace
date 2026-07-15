package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import org.springframework.stereotype.Service;

/** Coordinates the two provider reads needed for the Dashboard. */
@Service
public final class DashboardService {

    private static final String FALLBACK_GREETING = "Chào Quý khách";

    private final CustomerProfileReader customerProfileReader;
    private final AccountBalanceReader accountBalanceReader;

    public DashboardService(
            CustomerProfileReader customerProfileReader,
            AccountBalanceReader accountBalanceReader
    ) {
        this.customerProfileReader = customerProfileReader;
        this.accountBalanceReader = accountBalanceReader;
    }

    public DashboardResult load(RequestContext context) {
        CustomerIdentity customer = context.customerIdentity();

        DashboardResult.Greeting greeting = loadGreeting(
                customer.cifCode(),
                context.correlationId()
        );

        AvailableBalance balance = accountBalanceReader.read(
                customer.primaryAccountRef(),
                context.correlationId()
        );

        return new DashboardResult(
                greeting,
                new DashboardResult.Account(
                        balance.accountRef(),
                        DashboardResult.BalanceStatus.AVAILABLE,
                        balance.amount(),
                        balance.currency()
                ),
                context.correlationId(),
                context.requestTime()
        );
    }

    private DashboardResult.Greeting loadGreeting(
            String customerNo,
            String correlationId
    ) {
        try {
            CustomerProfile profile =
                    customerProfileReader.read(customerNo, correlationId);

            return new DashboardResult.Greeting(
                    "Chào " + profile.legalName(),
                    DashboardResult.SourceStatus.AVAILABLE
            );
        } catch (CustomerProfileUnavailableException exception) {
            return new DashboardResult.Greeting(
                    FALLBACK_GREETING,
                    DashboardResult.SourceStatus.FALLBACK
            );
        }
    }
}
