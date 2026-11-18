package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.dashboard.application.AccountBalanceReader;
import com.digitalbank.lending.bff.dashboard.application.AccountBalanceUnavailableException;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfile;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileReader;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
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

@Import(DashboardBalanceUnavailableWebIT.UnavailableProviderConfiguration.class)
class DashboardBalanceUnavailableWebIT extends AbstractBffWebIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void getDashboard_whenCoreBalanceIsUnavailable_shouldReturnNullBalanceField()
            throws Exception {
        String correlationId = "b329a632-c0b6-45ff-9cf8-73c1215d926e";

        var response = mockMvc.perform(get("/api/v1/dashboard")
                        .header("X-Correlation-ID", correlationId)
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();
        String responseJson = response.getContentAsString();
        DashboardResponse body = objectMapper.readValue(
                responseJson,
                DashboardResponse.class
        );
        JsonNode accountJson = objectMapper.readTree(responseJson)
                .path("data")
                .path("account");

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(body.data().greeting().text()).isEqualTo("Hello Nguyễn Văn A");
        assertThat(body.data().greeting().sourceStatus()).isEqualTo("AVAILABLE");
        assertThat(body.data().account().accountId()).isEqualTo("ACC-000001");
        assertThat(body.data().account().balanceStatus()).isEqualTo("UNAVAILABLE");
        assertThat(body.data().account().availableBalance()).isNull();
        assertThat(body.data().account().currency()).isEqualTo("VND");
        assertThat(body.meta().correlationId()).isEqualTo(correlationId);

        assertThat(accountJson.has("availableBalance")).isTrue();
        assertThat(accountJson.get("availableBalance").isNull()).isTrue();

        assertThat(responseJson)
                .doesNotContain("Account balance is unavailable")
                .doesNotContain("Service Unavailable")
                .doesNotContain("external-systems-simulator")
                .doesNotContain("RestClient");
    }

    @TestConfiguration
    static class UnavailableProviderConfiguration {

        @Bean
        @Primary
        CustomerProfileReader availableCustomerProfileReader() {
            return (customerNo, correlationId) ->
                    new CustomerProfile("Nguyễn Văn A");
        }

        @Bean
        @Primary
        AccountBalanceReader unavailableAccountBalanceReader() {
            return (accountRef, correlationId) -> {
                throw new AccountBalanceUnavailableException();
            };
        }
    }
}
