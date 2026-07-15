package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.AccountBalanceReader;
import com.digitalbank.lending.bff.dashboard.application.AccountBalanceUnavailableException;
import com.digitalbank.lending.bff.dashboard.application.AvailableBalance;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads account balances through the Simulator REST API.
 *
 * <p>The adapter is a Soft ACL between the Core Balance wire contract and the
 * Dashboard application model. It accepts only the requested active account,
 * VND currency code {@code 704}, and a non-negative available balance.
 *
 * <p>The adapter obtains a Service Token for Simulator calls. It does not
 * receive or forward the Customer Token. It also sends the request correlation
 * ID to the provider.
 */
@Component
public final class CoreBalanceRestClientAdapter implements AccountBalanceReader {

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    /**
     * Creates the Core Balance adapter.
     *
     * @param restClient the REST client configured for Simulator
     * @param tokenProvider the provider of BFF Service Tokens
     */
    public CoreBalanceRestClientAdapter(
            @Qualifier("dashboardSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    /**
     * Reads and validates one Core Balance response.
     *
     * @param accountRef the account reference sent to Core Balance
     * @param correlationId the correlation ID sent with the provider request
     * @return the balance accepted by the Dashboard application
     * @throws AccountBalanceUnavailableException if the response cannot be used
     */
    @Override
    public AvailableBalance read(String accountRef, String correlationId) {
        try {
            ServiceToken token = tokenProvider.getToken(ServiceTokenTarget.SIMULATOR);
            CoreBalanceWireResponse response = restClient.get()
                    .uri("/simulator/v1/core/accounts/{accountRef}/balances", accountRef)
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", correlationId)
                    .retrieve()
                    .body(CoreBalanceWireResponse.class);

            if (response == null
                    || !accountRef.equals(response.accountRef())
                    || !"A".equals(response.accountState())
                    || !"704".equals(response.currencyNumeric())
                    || response.availableFunds() == null
                    || response.availableFunds() < 0) {
                throw new AccountBalanceUnavailableException();
            }

            return new AvailableBalance(response.accountRef(), response.availableFunds(), "VND");
        } catch (AccountBalanceUnavailableException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new AccountBalanceUnavailableException();
        }
    }

    private record CoreBalanceWireResponse(
            String accountRef,
            String accountState,
            Long availableFunds,
            Long ledgerBalance,
            String currencyNumeric,
            Instant asOf
    ) {
    }
}
