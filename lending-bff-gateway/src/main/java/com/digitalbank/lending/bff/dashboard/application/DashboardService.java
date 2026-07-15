package com.digitalbank.lending.bff.dashboard.application;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import org.springframework.stereotype.Service;

/**
 * Coordinates the provider reads needed to build the Dashboard.
 *
 * <p>The service reads the customer profile for the greeting and the account
 * balance for the account summary. If CRM data is unavailable, it uses the
 * safe greeting {@code Chào Quý khách} and still reads Core Balance.
 *
 * <p>The service depends only on application ports. It does not use provider
 * HTTP clients or provider wire models.
 */
@Service
public final class DashboardService {

    private static final String FALLBACK_GREETING = "Chào Quý khách";

    private final CustomerProfileReader customerProfileReader;
    private final AccountBalanceReader accountBalanceReader;

    /**
     * Creates the Dashboard service.
     *
     * @param customerProfileReader the port used to read CRM profile data
     * @param accountBalanceReader the port used to read Core Balance data
     */
    public DashboardService(
            CustomerProfileReader customerProfileReader,
            AccountBalanceReader accountBalanceReader
    ) {
        this.customerProfileReader = customerProfileReader;
        this.accountBalanceReader = accountBalanceReader;
    }

    /**
     * Loads the Dashboard for one verified customer request.
     *
     * @param context the verified customer identity and request metadata
     * @return the composed Dashboard result
     * @throws AccountBalanceUnavailableException if Core Balance data cannot be used
     */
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

    /**
     * Builds a greeting from CRM or returns the safe fallback greeting.
     *
     * <p>Only {@link CustomerProfileUnavailableException} activates the
     * fallback. Other failures are not hidden by this method.
     *
     * @param customerNo the verified customer number
     * @param correlationId the request correlation ID
     * @return an available or fallback greeting
     */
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
