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

import java.util.Arrays;
import java.util.Optional;

/**
 * Reads CRM customer records through the Simulator REST API.
 *
 * <p>The adapter is a Soft ACL between the CRM wire contract and the
 * Dashboard application model. It accepts only a matching active record with
 * a non-blank legal name.
 *
 * <p>The adapter obtains a Service Token for Simulator calls. It does not
 * receive or forward the Customer Token. It also sends the request correlation
 * ID to the provider.
 *
 * <p>Expected CRM failures are converted to the safe
 * {@link CustomerProfileUnavailableException}. Service Token failures are not
 * converted to a greeting fallback.
 */
@Component
public final class CrmCustomerRestClientAdapter implements CustomerProfileReader {

    private static final Logger log =
            LoggerFactory.getLogger(CrmCustomerRestClientAdapter.class);

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    /**
     * Creates the CRM adapter.
     *
     * @param restClient the REST client configured for Simulator
     * @param tokenProvider the provider of BFF Service Tokens
     */
    public CrmCustomerRestClientAdapter(
            @Qualifier("dashboardSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    /**
     * Reads and validates one CRM customer record.
     *
     * @param customerNo the customer number sent to CRM
     * @param correlationId the correlation ID sent with the provider request
     * @return the customer profile accepted by the Dashboard application
     * @throws CustomerProfileUnavailableException if CRM data cannot be used
     */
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

    /**
     * Maps a valid active CRM response to the application model.
     *
     * @param response the CRM wire response
     * @param expectedCustomerNo the customer number requested by the BFF
     * @param correlationId the request correlation ID used for safe logging
     * @return the accepted customer profile
     * @throws CustomerProfileUnavailableException if the response is unusable
     */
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

        CrmRecordStatus recordStatus = CrmRecordStatus
                .fromWireCode(response.recordStatus())
                .orElseThrow(() ->
                        unavailable(
                                FailureCategory.INVALID_RESPONSE,
                                correlationId
                        )
                );

        if (recordStatus != CrmRecordStatus.ACTIVE) {
            throw unavailable(
                    FailureCategory.UNUSABLE_RECORD,
                    correlationId
            );
        }

        return new CustomerProfile(response.legalName());
    }

    /**
     * Converts an HTTP response error to a safe failure category.
     *
     * @param exception the CRM HTTP response exception
     * @return the safe category used for logging
     */
    private static FailureCategory httpFailureCategory(
            RestClientResponseException exception
    ) {
        if (exception.getStatusCode().value() == 404) {
            return FailureCategory.NOT_FOUND;
        }
        return FailureCategory.PROVIDER_HTTP_ERROR;
    }

    /**
     * Logs a safe CRM failure category and creates the application signal.
     *
     * @param category the safe failure category
     * @param correlationId the request correlation ID
     * @return the safe CRM-unavailable exception
     */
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

    private enum CrmRecordStatus {

        ACTIVE("A"),
        INACTIVE("I"),
        CLOSED("C");

        private final String wireCode;

        CrmRecordStatus(String wireCode) {
            this.wireCode = wireCode;
        }

        static Optional<CrmRecordStatus> fromWireCode(String wireCode) {
            return Arrays.stream(values())
                    .filter(status -> status.wireCode.equals(wireCode))
                    .findFirst();
        }
    }
}
