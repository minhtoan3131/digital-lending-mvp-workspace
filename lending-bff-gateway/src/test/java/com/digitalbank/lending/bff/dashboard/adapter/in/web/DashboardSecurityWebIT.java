package com.digitalbank.lending.bff.dashboard.adapter.in.web;

import com.digitalbank.lending.bff.dashboard.application.AccountBalanceReader;
import com.digitalbank.lending.bff.dashboard.application.CustomerProfileReader;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardSecurityWebIT {

    private static final String DASHBOARD_PATH = "/api/v1/dashboard";
    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String CORRELATION_ID =
            "b329a632-c0b6-45ff-9cf8-73c1215d926e";
    private static final String INVALID_TOKEN = "invalid-customer-token";
    private static final String EXPIRED_TOKEN = "expired-customer-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private CustomerProfileReader customerProfileReader;

    @MockitoBean
    private AccountBalanceReader accountBalanceReader;

    @Test
    void getDashboard_whenTokenIsMissing_shouldReturnUnauthorizedWithoutCallingProviders()
            throws Exception {
        var response = mockMvc.perform(get(DASHBOARD_PATH)
                        .header(CORRELATION_ID_HEADER, CORRELATION_ID))
                .andReturn()
                .getResponse();

        assertUnauthorizedResponse(response);
        then(customerProfileReader).shouldHaveNoInteractions();
        then(accountBalanceReader).shouldHaveNoInteractions();
    }

    @Test
    void getDashboard_whenScopeIsMissing_shouldReturnForbiddenWithoutCallingProviders()
            throws Exception {
        var response = mockMvc.perform(get(DASHBOARD_PATH)
                        .header(CORRELATION_ID_HEADER, CORRELATION_ID)
                        .with(SecurityTestUtils.validCustomerJwt("lending.application.submit")))
                .andReturn()
                .getResponse();

        ApiErrorResponse body = objectMapper.readValue(
                response.getContentAsString(),
                ApiErrorResponse.class
        );

        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(response.getHeader(CORRELATION_ID_HEADER)).isEqualTo(CORRELATION_ID);
        assertThat(body.error().code()).isEqualTo("FORBIDDEN");
        assertThat(body.error().message())
                .isEqualTo("You do not have permission to perform this request");
        assertThat(body.error().retryable()).isFalse();
        assertThat(body.meta().correlationId()).isEqualTo(CORRELATION_ID);
        then(customerProfileReader).shouldHaveNoInteractions();
        then(accountBalanceReader).shouldHaveNoInteractions();
    }

    @Test
    void getDashboard_whenTokenIsInvalid_shouldReturnUnauthorizedWithoutLeakingReason()
            throws Exception {
        given(jwtDecoder.decode(INVALID_TOKEN))
                .willThrow(new BadJwtException("JWT signature is invalid"));

        var response = mockMvc.perform(get(DASHBOARD_PATH)
                        .header(CORRELATION_ID_HEADER, CORRELATION_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + INVALID_TOKEN))
                .andReturn()
                .getResponse();

        assertUnauthorizedResponse(response);
        assertThat(response.getContentAsString())
                .doesNotContain(INVALID_TOKEN)
                .doesNotContain("signature")
                .doesNotContain("BadJwtException");
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer")
                .doesNotContain(INVALID_TOKEN)
                .doesNotContainIgnoringCase("signature");
        then(customerProfileReader).shouldHaveNoInteractions();
        then(accountBalanceReader).shouldHaveNoInteractions();
    }

    @Test
    void getDashboard_whenTokenIsExpired_shouldReturnUnauthorizedWithoutLeakingReason()
            throws Exception {
        OAuth2Error expiredTokenError = new OAuth2Error(
                "invalid_token",
                "JWT is expired",
                null
        );
        given(jwtDecoder.decode(EXPIRED_TOKEN))
                .willThrow(new JwtValidationException(
                        "JWT validation failed",
                        List.of(expiredTokenError)
                ));

        var response = mockMvc.perform(get(DASHBOARD_PATH)
                        .header(CORRELATION_ID_HEADER, CORRELATION_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + EXPIRED_TOKEN))
                .andReturn()
                .getResponse();

        assertUnauthorizedResponse(response);
        assertThat(response.getContentAsString())
                .doesNotContain(EXPIRED_TOKEN)
                .doesNotContainIgnoringCase("expired")
                .doesNotContain("JwtValidationException")
                .doesNotContain("JWT validation failed");

        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer")
                .doesNotContain(EXPIRED_TOKEN)
                .doesNotContainIgnoringCase("expired")
                .doesNotContain("JWT validation failed");
        then(customerProfileReader).shouldHaveNoInteractions();
        then(accountBalanceReader).shouldHaveNoInteractions();
    }

    private void assertUnauthorizedResponse(
            MockHttpServletResponse response
    ) throws Exception {
        String responseContent = response.getContentAsString();

        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getContentType())
                .isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getHeader(CORRELATION_ID_HEADER))
                .isEqualTo(CORRELATION_ID);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer");
        assertThat(responseContent).isNotBlank();

        ApiErrorResponse body = objectMapper.readValue(
                responseContent,
                ApiErrorResponse.class
        );

        assertThat(body.error().code()).isEqualTo("UNAUTHORIZED");
        assertThat(body.error().message())
                .isEqualTo("Authentication is required");
        assertThat(body.error().retryable()).isFalse();
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID);
    }
}
