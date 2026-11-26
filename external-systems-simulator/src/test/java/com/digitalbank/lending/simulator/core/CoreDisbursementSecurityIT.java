package com.digitalbank.lending.simulator.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects the security rule of the core transfer endpoint: only a token with the transfer scope
 * can call it. A rejected call writes nothing.
 */
@AutoConfigureMockMvc
class CoreDisbursementSecurityIT extends AbstractSimulatorSpringBootIT {

    private static final String BODY = """
            {
              "clientTransactionRef": "6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10",
              "creditAccountRef": "ACC-000001",
              "transactionAmount": 50000000,
              "currencyCode": "704"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void disburse_ShouldReturnUnauthorizedAndWriteNothing_WhenTokenIsMissing() throws Exception {
        int status = perform(null);

        assertThat(status).isEqualTo(401);
        assertNothingWritten();
    }

    @Test
    void disburse_ShouldReturnForbiddenAndWriteNothing_WhenScopeIsBalanceRead() throws Exception {
        int status = perform("saga-core-balance-token");

        assertThat(status).isEqualTo(403);
        assertNothingWritten();
    }

    @Test
    void disburse_ShouldReturnOk_WhenScopeIsCoreDisburse() throws Exception {
        int status = perform("saga-core-disburse-token");

        assertThat(status).isEqualTo(200);
        assertThat(journalStatuses()).containsExactly("SUCCESS");
    }

    private int perform(String token) throws Exception {
        MockHttpServletRequestBuilder request = post("/simulator/v1/core/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header("X-Correlation-ID", "11111111-1111-4111-8111-111111111111")
                .content(BODY);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private void assertNothingWritten() {
        Integer transactions = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);
        assertThat(transactions).isZero();
        assertThat(journalStatuses()).isEmpty();
    }

    private List<String> journalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal", String.class);
    }
}
