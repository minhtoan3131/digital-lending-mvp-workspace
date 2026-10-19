package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Verifies neutral ownership responses and committed ownership evidence.
 *
 * <p>Each test compares wrong-owner and missing requests. Their external
 * errors stay equal while only the verified ownership mismatch creates an
 * audit row.</p>
 */
class LoanApplicationOwnershipAuditIT extends AbstractContractSigningIT {

    @Test
    void get_ShouldHideExistenceAndAuditOnlyWrongOwner() throws Exception {
        LoanApplicationData before = seedApproved();

        MockHttpServletResponse wrongOwner = mockMvc.perform(
                        readRequest(
                                APPLICATION_ID,
                                OTHER_SUBJECT,
                                OTHER_CIF))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse();
        ApiErrorResponse.ApiError expected = assertNotFound(wrongOwner);

        assertOwnershipAudit("READ_APPLICATION", OTHER_SUBJECT);
        assertThat(reload()).isEqualTo(before);

        MockHttpServletResponse missing = mockMvc.perform(
                        readRequest(MISSING_ID, SUBJECT, CIF))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse();

        assertThat(assertNotFound(missing)).isEqualTo(expected);
        assertThat(auditCount()).isEqualTo(1);
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldHideExistenceAndAuditOnlyWrongOwnerBeforeOtp() throws Exception {
        LoanApplicationData before = seedApproved();

        MockHttpServletResponse wrongOwner = mockMvc.perform(
                        signRequest(
                                APPLICATION_ID,
                                OTHER_SUBJECT,
                                OTHER_CIF,
                                "1.0",
                                OTP))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse();
        ApiErrorResponse.ApiError expected = assertNotFound(wrongOwner);

        assertOwnershipAudit("SIGN_CONTRACT", OTHER_SUBJECT);
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();

        MockHttpServletResponse missing = mockMvc.perform(
                        signRequest(MISSING_ID, SUBJECT, CIF, "1.0", OTP))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse();

        assertThat(assertNotFound(missing)).isEqualTo(expected);
        assertThat(auditCount()).isEqualTo(1);
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    private ApiErrorResponse.ApiError assertNotFound(
            MockHttpServletResponse response) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                response.getContentAsString(),
                ApiErrorResponse.class);
        assertThat(body.error().code()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(body.error().message())
                .isEqualTo("The requested resource was not found.");
        assertThat(body.error().retryable()).isFalse();
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID.toString());
        assertThat(response.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID.toString());
        return body.error();
    }

    private void assertOwnershipAudit(
            String action,
            String principalId) {
        assertThat(auditRows()).singleElement().satisfies(row -> {
            assertThat(row.eventType())
                    .isEqualTo("RESOURCE_OWNERSHIP_VIOLATION");
            assertThat(row.principalType()).isEqualTo("CUSTOMER");
            assertThat(row.principalId()).isEqualTo(principalId);
            assertThat(row.action()).isEqualTo(action);
            assertThat(row.resourceType()).isEqualTo("LOAN_APPLICATION");
            assertThat(row.resourceId()).isEqualTo(APPLICATION_ID);
            assertThat(row.outcome()).isEqualTo("REJECTED");
            assertThat(row.reasonCode()).isEqualTo("OWNERSHIP_MISMATCH");
            assertThat(row.correlationId()).isEqualTo(CORRELATION_ID);
            assertThat(row.evidenceReference()).isNull();
            assertThat(row.payload()).isEqualTo("{}");
            assertThat(row.createdAt()).isNotNull();
        });
    }
}
