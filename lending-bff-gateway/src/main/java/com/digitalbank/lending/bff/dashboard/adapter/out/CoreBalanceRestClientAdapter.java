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

/** REST and Soft ACL adapter for the Core Balance provider. */
@Component
public final class CoreBalanceRestClientAdapter implements AccountBalanceReader {

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    public CoreBalanceRestClientAdapter(
            @Qualifier("dashboardSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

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
