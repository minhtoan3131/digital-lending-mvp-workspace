package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileReader;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** REST and Soft ACL adapter for the CRM provider. */
@Component
public final class CrmCustomerRestClientAdapter implements CustomerProfileReader {

    private static final Logger log =
            LoggerFactory.getLogger(CrmCustomerRestClientAdapter.class);

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    public CrmCustomerRestClientAdapter(
            @Qualifier("dashboardSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public CustomerProfile read(String customerNo, String correlationId) {
        try {
            ServiceToken token = tokenProvider.getToken(ServiceTokenTarget.SIMULATOR);
            CrmCustomerWireResponse response = restClient.get()
                    .uri("/simulator/v1/crm/customer-records/{customerNo}", customerNo)
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", correlationId)
                    .retrieve()
                    .body(CrmCustomerWireResponse.class);

            return mapUsableProfile(response, customerNo, correlationId);
        } catch (CustomerProfileUnavailableException exception) {
            throw exception;
        } catch (ResourceAccessException exception) {
            throw unavailable(FailureCategory.TIMEOUT_OR_IO, correlationId);
        } catch (RestClientResponseException exception) {
            throw unavailable(httpFailureCategory(exception), correlationId);
        } catch (RestClientException exception) {
            throw unavailable(FailureCategory.INVALID_RESPONSE, correlationId);
        }
        // Intentionally do not catch Exception here.
        // Service-token failures are not CRM profile failures and must not trigger a fallback.
        // They must propagate unchanged so BffGlobalExceptionHandler can return
        // the appropriate service-unavailable response.
    }

    private static CustomerProfile mapUsableProfile(
            CrmCustomerWireResponse response,
            String expectedCustomerNo,
            String correlationId
    ) {
        if (response == null
                || !expectedCustomerNo.equals(response.customerNo())
                || response.legalName() == null
                || response.legalName().isBlank()) {
            throw unavailable(FailureCategory.INVALID_RESPONSE, correlationId);
        }

        if (!"A".equals(response.recordStatus())) {
            throw unavailable(FailureCategory.UNUSABLE_RECORD, correlationId);
        }

        return new CustomerProfile(response.legalName());
    }

    private static FailureCategory httpFailureCategory(
            RestClientResponseException exception
    ) {
        if (exception.getStatusCode().value() == 404) {
            return FailureCategory.NOT_FOUND;
        }
        return FailureCategory.PROVIDER_HTTP_ERROR;
    }

    private static CustomerProfileUnavailableException unavailable(
            FailureCategory category,
            String correlationId
    ) {
        log.warn(
                "CRM profile is unavailable. category={} correlationId={}",
                category,
                correlationId
        );
        return new CustomerProfileUnavailableException();
    }

    private record CrmCustomerWireResponse(
            String customerNo,
            String customerType,
            String legalName,
            String recordStatus,
            String preferredLanguage
    ) {
    }

    private enum FailureCategory {
        NOT_FOUND,
        TIMEOUT_OR_IO,
        PROVIDER_HTTP_ERROR,
        INVALID_RESPONSE,
        UNUSABLE_RECORD
    }
}
