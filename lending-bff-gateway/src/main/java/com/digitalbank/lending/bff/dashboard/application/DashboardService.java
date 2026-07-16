package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import org.springframework.stereotype.Service;

/**
 * Coordinates the provider reads needed to build the Dashboard.
 *
 * <p>If CRM data is unavailable, the service uses a safe greeting fallback.
 * If Core Balance data is unavailable, it returns an unavailable account
 * summary without inventing a zero balance.
 *
 * <p>The service depends only on application ports. It does not use provider
 * HTTP clients or provider wire models.
 */
@Service
public final class DashboardService {

    private static final String FALLBACK_GREETING = "Chào Quý khách";
    private static final String DASHBOARD_CURRENCY = "VND";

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
        DashboardResult.Account account = loadAccount(
                customer.primaryAccountRef(),
                context.correlationId()
        );

        return new DashboardResult(
                greeting,
                account,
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

    private DashboardResult.Account loadAccount(
            String accountRef,
            String correlationId
    ) {
        try {
            AvailableBalance balance =
                    accountBalanceReader.read(accountRef, correlationId);

            return new DashboardResult.Account(
                    balance.accountRef(),
                    DashboardResult.BalanceStatus.AVAILABLE,
                    balance.amount(),
                    balance.currency()
            );
        } catch (AccountBalanceUnavailableException exception) {
            return new DashboardResult.Account(
                    accountRef,
                    DashboardResult.BalanceStatus.UNAVAILABLE,
                    null,
                    DASHBOARD_CURRENCY
            );
        }
    }
}
