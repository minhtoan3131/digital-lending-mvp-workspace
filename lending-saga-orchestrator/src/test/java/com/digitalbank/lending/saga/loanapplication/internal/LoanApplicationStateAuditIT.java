package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Verifies sign state-audit classification and no-audit partitions.
 */
class LoanApplicationStateAuditIT extends AbstractContractSigningIT {

    @ParameterizedTest
    @EnumSource(value = LoanApplicationStatus.class,
            names = {"PENDING_EVALUATION", "MANUAL_REVIEW", "REJECTED"})
    void sign_ShouldAuditApplicationNotApprovedBeforeOtp(
            LoanApplicationStatus status) throws Exception {
        LoanApplicationData before = store.insert(
                application(APPLICATION_ID, SUBJECT, CIF, status));

        MockHttpServletResponse response = mockMvc.perform(
                        signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", OTP))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse();

        assertStateConflict(response);
        assertStateAudit("APPLICATION_NOT_APPROVED");
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldAuditVersionConflictWithoutChangingSignedRow() throws Exception {
        seedApproved();
        signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        assertThat(auditCount()).isZero();
        Mockito.clearInvocations(otpVerifier);

        MockHttpServletResponse response = mockMvc.perform(
                        signRequest(
                                APPLICATION_ID,
                                SUBJECT,
                                CIF,
                                "1.00",
                                OTP))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse();

        assertStateConflict(response);
        assertStateAudit("CONTRACT_VERSION_CONFLICT");
        assertThat(reload()).isEqualTo(signed);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldCreateNoAudit_WhenOtpIsRejected() throws Exception {
        LoanApplicationData before = seedApproved();
        given(otpVerifier.verify(anyString())).willReturn(false);

        mockMvc.perform(signRequest(
                        APPLICATION_ID,
                        SUBJECT,
                        CIF,
                        "1.0",
                        OTP))
                .andExpect(status().isUnprocessableEntity());

        assertThat(auditCount()).isZero();
        assertThat(reload()).isEqualTo(before);
    }

    @Test
    void sign_ShouldCreateNoAudit_WhenSameVersionIsReplayed() throws Exception {
        seedApproved();
        signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        assertThat(auditCount()).isZero();
        Mockito.clearInvocations(otpVerifier);

        mockMvc.perform(signRequest(
                        APPLICATION_ID,
                        SUBJECT,
                        CIF,
                        "1.0",
                        "000000"))
                .andExpect(status().isOk());

        assertThat(auditCount()).isZero();
        assertThat(reload()).isEqualTo(signed);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    private void assertStateConflict(
            MockHttpServletResponse response) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                response.getContentAsString(),
                ApiErrorResponse.class);
        assertThat(body.error().code())
                .isEqualTo("APPLICATION_STATE_CONFLICT");
        assertThat(body.error().retryable()).isFalse();
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID.toString());
        assertThat(response.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID.toString());
    }

    private void assertStateAudit(String reasonCode) {
        assertThat(auditRows()).singleElement().satisfies(row -> {
            assertThat(row.eventType())
                    .isEqualTo("APPLICATION_STATE_GUARD_REJECTED");
            assertThat(row.principalType()).isEqualTo("CUSTOMER");
            assertThat(row.principalId()).isEqualTo(SUBJECT);
            assertThat(row.action()).isEqualTo("SIGN_CONTRACT");
            assertThat(row.resourceType()).isEqualTo("LOAN_APPLICATION");
            assertThat(row.resourceId()).isEqualTo(APPLICATION_ID);
            assertThat(row.outcome()).isEqualTo("REJECTED");
            assertThat(row.reasonCode()).isEqualTo(reasonCode);
            assertThat(row.correlationId()).isEqualTo(CORRELATION_ID);
            assertThat(row.evidenceReference()).isNull();
            assertThat(row.payload()).isEqualTo("{}");
            assertThat(row.createdAt()).isNotNull();
        });
    }
}
