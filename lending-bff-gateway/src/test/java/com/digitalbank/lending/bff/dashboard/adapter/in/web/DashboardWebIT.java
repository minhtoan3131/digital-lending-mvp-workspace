package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.dashboard.application.AccountBalanceReader;
import com.digitalbank.lending.bff.dashboard.application.AvailableBalance;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileReader;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@Import(DashboardWebIT.FakeProviderConfiguration.class)
class DashboardWebIT extends AbstractBffWebIntegrationTest {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String UUID_REGEX =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getDashboard_whenTokenAndProvidersAreValid_shouldReturnDashboardContract()
            throws Exception {
        String correlationId = "b329a632-c0b6-45ff-9cf8-73c1215d926e";

        var response = mockMvc.perform(get("/api/v1/dashboard")
                        .header(CORRELATION_ID_HEADER, correlationId)
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();
        DashboardResponse body = objectMapper.readValue(
                response.getContentAsString(),
                DashboardResponse.class
        );

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.getHeader(CORRELATION_ID_HEADER)).isEqualTo(correlationId);
        assertThat(body.data().greeting().text()).isEqualTo("Hello Nguyễn Văn A");
        assertThat(body.data().greeting().sourceStatus()).isEqualTo("AVAILABLE");
        assertThat(body.data().account().accountId()).isEqualTo("ACC-000001");
        assertThat(body.data().account().balanceStatus()).isEqualTo("AVAILABLE");
        assertThat(body.data().account().availableBalance()).isEqualTo(25_000_000L);
        assertThat(body.data().account().currency()).isEqualTo("VND");
        assertThat(body.meta().correlationId()).isEqualTo(correlationId);
    }

    @Test
    void getDashboard_whenCorrelationIdIsMissing_shouldGenerateAndReuseCorrelationId()
            throws Exception {
        var response = mockMvc.perform(get("/api/v1/dashboard")
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();
        DashboardResponse body = objectMapper.readValue(
                response.getContentAsString(),
                DashboardResponse.class
        );

        String generatedCorrelationId = response.getHeader(CORRELATION_ID_HEADER);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(generatedCorrelationId)
                .isNotBlank()
                .matches(UUID_REGEX);
        assertThat(body.meta().correlationId()).isEqualTo(generatedCorrelationId);
    }

    @TestConfiguration
    static class FakeProviderConfiguration {

        @Bean
        @Primary
        CustomerProfileReader fakeCustomerProfileReader() {
            return (customerNo, correlationId) ->
                    new CustomerProfile("Nguyễn Văn A");
        }

        @Bean
        @Primary
        AccountBalanceReader fakeAccountBalanceReader() {
            return (accountRef, correlationId) -> new AvailableBalance(
                    "ACC-000001",
                    25_000_000L,
                    "VND"
            );
        }
    }
}
