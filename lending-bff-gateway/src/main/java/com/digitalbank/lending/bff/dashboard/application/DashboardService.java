package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import org.springframework.stereotype.Service;

/** Coordinates the two provider reads needed for the Dashboard. */
@Service
public final class DashboardService {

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

        CustomerProfile profile = customerProfileReader.read(
                customer.cifCode(),
                context.correlationId()
        );
        AvailableBalance balance = accountBalanceReader.read(
                customer.primaryAccountRef(),
                context.correlationId()
        );

        return new DashboardResult(
                new DashboardResult.Greeting(
                        "Chào " + profile.legalName(),
                        DashboardResult.SourceStatus.AVAILABLE
                ),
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
}
