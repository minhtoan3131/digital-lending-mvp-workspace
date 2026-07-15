package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.AvailableBalance;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DashboardProviderAdaptersTest {

    private static final String CORRELATION_ID =
            "b329a632-c0b6-45ff-9cf8-73c1215d926e";

    private MockWebServer server;
    private RestClient restClient;
    private final ServiceTokenProvider tokenProvider = target -> new ServiceToken(
            "service-token-value",
            "Bearer",
            Instant.now().plusSeconds(300)
    );

    @BeforeEach
    void startServer() throws IOException {
        server = new MockWebServer();
        server.start();
        restClient = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .build();
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    @Test
    void readCustomerProfile_whenCrmReturnsActiveRecord_shouldMapAvailableProfile()
            throws Exception {
        server.enqueue(jsonResponse(crmResponse("A")));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        CustomerProfile result = adapter.read("CIF000001", CORRELATION_ID);

        assertThat(result.legalName()).isEqualTo("Nguyễn Văn A");
        assertProviderRequest(
                server.takeRequest(),
                "/simulator/v1/crm/customer-records/CIF000001"
        );
    }

    @Test
    void readCustomerProfile_whenCrmRecordIsInactive_shouldSignalUnavailable() {
        server.enqueue(jsonResponse(crmResponse("I")));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        assertThatThrownBy(() -> adapter.read("CIF000001", CORRELATION_ID))
                .isInstanceOf(CustomerProfileUnavailableException.class)
                .hasMessage("Customer profile is unavailable");
    }

    @Test
    void readCustomerProfile_whenCrmReturnsNotFound_shouldSignalUnavailable() {
        server.enqueue(new MockResponse().setResponseCode(404));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        assertThatThrownBy(() -> adapter.read("CIF000001", CORRELATION_ID))
                .isInstanceOf(CustomerProfileUnavailableException.class)
                .hasMessage("Customer profile is unavailable");
    }

    @Test
    void readCustomerProfile_whenCrmReturnsServerError_shouldSignalUnavailable() {
        server.enqueue(new MockResponse()
                .setResponseCode(503)
                .setBody("raw provider error must not escape"));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        assertThatThrownBy(() -> adapter.read("CIF000001", CORRELATION_ID))
                .isInstanceOf(CustomerProfileUnavailableException.class)
                .hasMessage("Customer profile is unavailable")
                .hasMessageNotContaining("raw provider error");
    }

    @Test
    void readCustomerProfile_whenCrmReturnsMalformedJson_shouldSignalUnavailable() {
        server.enqueue(jsonResponse("{not-json"));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        assertThatThrownBy(() -> adapter.read("CIF000001", CORRELATION_ID))
                .isInstanceOf(CustomerProfileUnavailableException.class)
                .hasMessage("Customer profile is unavailable")
                .hasMessageNotContaining("{not-json");
    }

    @Test
    void readCustomerProfile_whenCrmTimesOut_shouldSignalUnavailable() {
        server.enqueue(jsonResponse(crmResponse("A"))
                .setBodyDelay(1, TimeUnit.SECONDS));
        CrmCustomerRestClientAdapter adapter =
                new CrmCustomerRestClientAdapter(shortTimeoutRestClient(), tokenProvider);

        assertThatThrownBy(() -> adapter.read("CIF000001", CORRELATION_ID))
                .isInstanceOf(CustomerProfileUnavailableException.class)
                .hasMessage("Customer profile is unavailable");
    }

    @Test
    void readBalance_whenCoreReturnsActiveVndAccount_shouldMapAvailableBalance()
            throws Exception {
        server.enqueue(jsonResponse("""
                {
                  "accountRef": "ACC-000001",
                  "accountState": "A",
                  "availableFunds": 25000000,
                  "ledgerBalance": 27000000,
                  "currencyNumeric": "704",
                  "asOf": "2026-06-17T10:20:00Z"
                }
                """));
        CoreBalanceRestClientAdapter adapter =
                new CoreBalanceRestClientAdapter(restClient, tokenProvider);

        AvailableBalance result = adapter.read("ACC-000001", CORRELATION_ID);

        assertThat(result.accountRef()).isEqualTo("ACC-000001");
        assertThat(result.amount()).isEqualTo(25_000_000L);
        assertThat(result.currency()).isEqualTo("VND");
        assertProviderRequest(
                server.takeRequest(),
                "/simulator/v1/core/accounts/ACC-000001/balances"
        );
    }

    private RestClient shortTimeoutRestClient() {
        Duration timeout = Duration.ofMillis(100);
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout);

        return RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(requestFactory)
                .build();
    }

    private static String crmResponse(String recordStatus) {
        return """
                {
                  "customerNo": "CIF000001",
                  "customerType": "INDIVIDUAL",
                  "legalName": "Nguyễn Văn A",
                  "recordStatus": "%s",
                  "preferredLanguage": "vi"
                }
                """.formatted(recordStatus);
    }

    private static MockResponse jsonResponse(String body) {
        return new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .setBody(body);
    }

    private static void assertProviderRequest(RecordedRequest request, String path) {
        assertThat(request.getPath()).isEqualTo(path);
        assertThat(request.getHeader("Authorization"))
                .isEqualTo("Bearer service-token-value");
        assertThat(request.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID);
        assertThat(request.getHeader("Authorization")).doesNotContain("customer");
    }
}
