package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileReader;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** REST and Soft ACL adapter for the CRM provider. */
@Component
public final class CrmCustomerRestClientAdapter implements CustomerProfileReader {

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

            if (response == null
                    || !customerNo.equals(response.customerNo())
                    || !"A".equals(response.recordStatus())
                    || response.legalName() == null
                    || response.legalName().isBlank()) {
                throw new CustomerProfileUnavailableException();
            }

            return new CustomerProfile(response.legalName());
        } catch (CustomerProfileUnavailableException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new CustomerProfileUnavailableException();
        }
    }

    private record CrmCustomerWireResponse(
            String customerNo,
            String customerType,
            String legalName,
            String recordStatus,
            String preferredLanguage
    ) {
    }
}
