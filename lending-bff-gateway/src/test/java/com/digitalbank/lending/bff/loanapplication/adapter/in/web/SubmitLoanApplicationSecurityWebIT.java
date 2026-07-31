package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.authorizedRequest;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.request;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.result;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.validBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects authentication, authorization, and trusted customer identity.
 *
 * <p>Security failures must stop before Saga invocation and must not expose
 * raw token or decoder details. Public headers cannot replace verified JWT
 * claims.</p>
 */
class SubmitLoanApplicationSecurityWebIT extends AbstractBffWebIntegrationTest {

    private static final String INVALID_CUSTOMER_TOKEN = "invalid-customer-token";
    private static final String EXPIRED_CUSTOMER_TOKEN = "expired-customer-token";

    @MockitoBean
    private SagaLoanApplicationSubmissionPort submissionPort;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void submit_ShouldReturnUnauthorizedWithoutCallingSaga_WhenTokenIsMissing()
            throws Exception {
        mockMvc.perform(request(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized());

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that scopes of other customer APIs cannot authorize submission.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "lending.dashboard.read",
            "lending.document.upload"
    })
    void submit_ShouldReturnForbiddenWithoutCallingSaga_WhenScopeIsWrong(String scope)
            throws Exception {
        mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .with(SecurityTestUtils.validCustomerJwt(scope)))
                .andExpect(status().isForbidden());

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that untrusted public headers cannot replace verified JWT identity.
     */
    @Test
    void submit_ShouldUseJwtIdentity_WhenPublicHeadersTryToOverrideCustomer()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(false));

        mockMvc.perform(
                        authorizedRequest(validBody(), IDEMPOTENCY_KEY)
                                .header("X-Customer-Subject", "attacker-subject")
                                .header("X-Customer-Cif-Code", "ATTACKER01"))
                .andExpect(status().isAccepted());

        ArgumentCaptor<SubmitLoanApplicationCommand> captor =
                ArgumentCaptor.forClass(SubmitLoanApplicationCommand.class);
        then(submissionPort).should().submit(captor.capture());

        assertThat(captor.getValue().requestContext().customerIdentity().subject())
                .isEqualTo("customer-user-001");
        assertThat(captor.getValue().requestContext().customerIdentity().cifCode())
                .isEqualTo("CIF000001");
    }

    /**
     * Verifies that an invalid raw token produces a safe 401 response.
     */
    @Test
    void submit_ShouldReturnSafeUnauthorized_WhenCustomerTokenIsInvalid()
            throws Exception {
        given(jwtDecoder.decode(INVALID_CUSTOMER_TOKEN))
                .willThrow(new BadJwtException("JWT signature is invalid"));

        String response = mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + INVALID_CUSTOMER_TOKEN))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response)
                .doesNotContain(INVALID_CUSTOMER_TOKEN)
                .doesNotContainIgnoringCase("signature")
                .doesNotContain("BadJwtException");
        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that token validation details are hidden for an expired token.
     */
    @Test
    void submit_ShouldReturnSafeUnauthorized_WhenCustomerTokenIsExpired()
            throws Exception {
        OAuth2Error expired = new OAuth2Error(
                "invalid_token",
                "JWT is expired",
                null);
        given(jwtDecoder.decode(EXPIRED_CUSTOMER_TOKEN))
                .willThrow(new JwtValidationException(
                        "JWT validation failed",
                        List.of(expired)));

        String response = mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + EXPIRED_CUSTOMER_TOKEN))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response)
                .doesNotContain(EXPIRED_CUSTOMER_TOKEN)
                .doesNotContainIgnoringCase("expired")
                .doesNotContain("JwtValidationException");
        then(submissionPort).shouldHaveNoInteractions();
    }
}
