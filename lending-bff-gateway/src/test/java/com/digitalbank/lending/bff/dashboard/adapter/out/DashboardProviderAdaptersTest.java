package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.dashboard.application.AvailableBalance;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import java.io.IOException;
import java.time.Instant;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardProviderAdaptersTest {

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
        restClient = RestClient.builder().baseUrl(server.url("/").toString()).build();
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    @Test
    void readCustomerProfile_whenCrmReturnsActiveRecord_shouldMapAvailableProfile() throws Exception {
        server.enqueue(jsonResponse("""
                {
                  "customerNo": "CIF000001",
                  "customerType": "INDIVIDUAL",
                  "legalName": "Nguyễn Văn A",
                  "recordStatus": "A",
                  "preferredLanguage": "vi"
                }
                """));
        CrmCustomerRestClientAdapter adapter = new CrmCustomerRestClientAdapter(restClient, tokenProvider);

        CustomerProfile result = adapter.read(
                "CIF000001",
                "b329a632-c0b6-45ff-9cf8-73c1215d926e"
        );

        assertThat(result.legalName()).isEqualTo("Nguyễn Văn A");
        assertProviderRequest(
                server.takeRequest(),
                "/simulator/v1/crm/customer-records/CIF000001"
        );
    }

    @Test
    void readBalance_whenCoreReturnsActiveVndAccount_shouldMapAvailableBalance() throws Exception {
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
        CoreBalanceRestClientAdapter adapter = new CoreBalanceRestClientAdapter(restClient, tokenProvider);

        AvailableBalance result = adapter.read(
                "ACC-000001",
                "b329a632-c0b6-45ff-9cf8-73c1215d926e"
        );

        assertThat(result.accountRef()).isEqualTo("ACC-000001");
        assertThat(result.amount()).isEqualTo(25_000_000L);
        assertThat(result.currency()).isEqualTo("VND");
        assertProviderRequest(
                server.takeRequest(),
                "/simulator/v1/core/accounts/ACC-000001/balances"
        );
    }

    private static MockResponse jsonResponse(String body) {
        return new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .setBody(body);
    }

    private static void assertProviderRequest(RecordedRequest request, String path) {
        assertThat(request.getPath()).isEqualTo(path);
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer service-token-value");
        assertThat(request.getHeader("X-Correlation-ID"))
                .isEqualTo("b329a632-c0b6-45ff-9cf8-73c1215d926e");
        assertThat(request.getHeader("Authorization")).doesNotContain("customer");
    }
}
