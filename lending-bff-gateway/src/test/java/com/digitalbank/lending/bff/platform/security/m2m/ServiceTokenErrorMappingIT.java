package com.digitalbank.lending.bff.platform.security.m2m;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests error mapping for service token failures.
 *
 * <p>This test checks that a service token failure is mapped to a safe
 * BFF error response.
 *
 * <p>The response must not expose the service client secret, raw access
 * token, or token request fields.
 *
 * <p>This test uses a test controller to throw the exception directly.
 * It does not call real Keycloak.
 */
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import({
        ServiceTokenErrorMappingIT.FailureControllerConfiguration.class
})
class ServiceTokenErrorMappingIT extends AbstractBffWebIntegrationTest {

    @Test
    void serviceTokenFailure_ShouldReturnClientSafeError_WhenServiceTokenIsUnavailable() throws Exception {
        mockMvc.perform(get("/api/v1/_test/m2m-token-failure"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("DOWNSTREAM_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true))
                .andExpect(content().string(not(containsString("local_bff_service_client_secret"))))
                .andExpect(content().string(not(containsString("access_token"))))
                .andExpect(content().string(not(containsString("client_secret"))));
    }

    /**
     * Provides a test controller for service token error mapping.
     */
    @TestConfiguration
    static class FailureControllerConfiguration {

        /**
         * Test controller that throws a service token failure.
         */
        @RestController
        static class FailureController {

            /**
             * Throws a service token failure for error mapping tests.
             */
            @GetMapping("/api/v1/_test/m2m-token-failure")
            void fail() {
                throw new ServiceTokenUnavailableException(
                        ServiceTokenTarget.SAGA,
                        "Unable to obtain service token from identity provider"
                );
            }
        }
    }
}