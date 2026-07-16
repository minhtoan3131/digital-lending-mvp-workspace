package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.AccountBalanceReader;
import com.digitalbank.lending.bff.dashboard.application.AccountBalanceUnavailableException;
import com.digitalbank.lending.bff.dashboard.application.AvailableBalance;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Reads account balances through the Simulator REST API.
 *
 * <p>The adapter is a Soft ACL between the Core Balance wire contract and the
 * Dashboard application model. It accepts only the requested active account,
 * VND currency code {@code 704}, and a non-negative available balance.
 *
 * <p>Expected Core Balance failures are converted to the safe
 * {@link AccountBalanceUnavailableException}. Service Token failures are not
 * converted to a balance fallback.
 */
@Component
public final class CoreBalanceRestClientAdapter implements AccountBalanceReader {

    private static final Logger log =
            LoggerFactory.getLogger(CoreBalanceRestClientAdapter.class);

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

            return mapUsableBalance(response, accountRef, correlationId);
        } catch (AccountBalanceUnavailableException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw unavailable(FailureCategory.TIMEOUT_OR_IO, correlationId);
        } catch (RestClientResponseException exception) {
            throw unavailable(httpFailureCategory(exception), correlationId);
        } catch (RestClientException exception) {
            throw unavailable(FailureCategory.INVALID_RESPONSE, correlationId);
        }
        // Do not catch Exception or RuntimeException here.
        // Service-token failures and unexpected programming failures must propagate.
    }

    private static AvailableBalance mapUsableBalance(
            CoreBalanceWireResponse response,
            String expectedAccountRef,
            String correlationId
    ) {
        if (response == null
                || !expectedAccountRef.equals(response.accountRef())
                || response.availableFunds() == null
                || response.availableFunds() < 0) {
            throw unavailable(FailureCategory.INVALID_RESPONSE, correlationId);
        }

        CoreAccountState accountState = CoreAccountState
                .fromWireCode(response.accountState())
                .orElseThrow(() ->
                        unavailable(
                                FailureCategory.INVALID_RESPONSE,
                                correlationId
                        )
                );

        if (accountState != CoreAccountState.ACTIVE) {
            throw unavailable(
                    FailureCategory.UNUSABLE_ACCOUNT,
                    correlationId
            );
        }

        SupportedCurrency currency = SupportedCurrency
                .fromNumericCode(response.currencyNumeric())
                .orElseThrow(() ->
                        unavailable(
                                FailureCategory.UNSUPPORTED_CURRENCY,
                                correlationId
                        )
                );

        return new AvailableBalance(
                response.accountRef(),
                response.availableFunds(),
                currency.alphabeticCode()
        );
    }

    private static FailureCategory httpFailureCategory(
            RestClientResponseException exception
    ) {
        if (exception.getStatusCode().value() == 404) {
            return FailureCategory.NOT_FOUND;
        }
        return FailureCategory.PROVIDER_HTTP_ERROR;
    }

    private static AccountBalanceUnavailableException unavailable(
            FailureCategory category,
            String correlationId
    ) {
        log.warn(
                "Core balance is unavailable. category={} correlationId={}",
                category,
                correlationId
        );
        return new AccountBalanceUnavailableException();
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

    private enum FailureCategory {
        NOT_FOUND,
        TIMEOUT_OR_IO,
        PROVIDER_HTTP_ERROR,
        INVALID_RESPONSE,
        UNUSABLE_ACCOUNT,
        UNSUPPORTED_CURRENCY
    }

    private enum CoreAccountState {

        ACTIVE("A"),
        BLOCKED("B"),
        CLOSED("C");

        private final String wireCode;

        CoreAccountState(String wireCode) {
            this.wireCode = wireCode;
        }

        static Optional<CoreAccountState> fromWireCode(String wireCode) {
            return Arrays.stream(values())
                    .filter(state -> state.wireCode.equals(wireCode))
                    .findFirst();
        }
    }

    private enum SupportedCurrency {

        VND("704", "VND");

        private final String numericCode;
        private final String alphabeticCode;

        SupportedCurrency(
                String numericCode,
                String alphabeticCode
        ) {
            this.numericCode = numericCode;
            this.alphabeticCode = alphabeticCode;
        }

        static Optional<SupportedCurrency> fromNumericCode(
                String numericCode
        ) {
            return Arrays.stream(values())
                    .filter(currency ->
                            currency.numericCode.equals(numericCode)
                    )
                    .findFirst();
        }

        String alphabeticCode() {
            return alphabeticCode;
        }
    }
}
