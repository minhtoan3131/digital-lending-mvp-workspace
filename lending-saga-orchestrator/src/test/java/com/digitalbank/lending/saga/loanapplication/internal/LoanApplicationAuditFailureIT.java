package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Verifies fail-closed behavior when required audit recording is unavailable.
 *
 * <p>The audit use case is replaced only in this specialized context. Tests
 * assert the safe response, unchanged business state, one recording attempt,
 * no OTP call, and no private failure text in body or logs.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class LoanApplicationAuditFailureIT extends AbstractContractSigningIT {

    private static final String PRIVATE_FAILURE =
            "PRIVATE_AUDIT_DATABASE_FAILURE";

    @MockitoBean
    private RecordSecurityAuditEventUseCase auditUseCase;

    @BeforeEach
    void failRequiredAudit() {
        willThrow(new SecurityAuditPersistenceException(
                new DataAccessResourceFailureException(
                        PRIVATE_FAILURE + SUBJECT + CIF + OTP)))
                .given(auditUseCase)
                .record(any());
    }

    @Test
    void get_ShouldReturnSafe500AndKeepState_WhenOwnershipAuditFails(
            CapturedOutput output) throws Exception {
        LoanApplicationData before = seedApproved();

        MockHttpServletResponse response = mockMvc.perform(
                        readRequest(
                                APPLICATION_ID,
                                OTHER_SUBJECT,
                                OTHER_CIF))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse();

        assertAuditFailure(response, output);
        assertThat(reload()).isEqualTo(before);
        assertThat(auditCount()).isZero();
        then(auditUseCase).should().record(any());
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldReturnSafe500WithoutOtpOrWrite_WhenOwnershipAuditFails(
            CapturedOutput output) throws Exception {
        LoanApplicationData before = seedApproved();

        MockHttpServletResponse response = mockMvc.perform(
                        signRequest(
                                APPLICATION_ID,
                                OTHER_SUBJECT,
                                OTHER_CIF,
                                "1.0",
                                OTP))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse();

        assertAuditFailure(response, output);
        assertThat(reload()).isEqualTo(before);
        assertThat(auditCount()).isZero();
        then(auditUseCase).should().record(any());
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldReturnSafe500WithoutOtpOrWrite_WhenStateAuditFails(
            CapturedOutput output) throws Exception {
        LoanApplicationData before = store.insert(application(
                APPLICATION_ID,
                SUBJECT,
                CIF,
                LoanApplicationStatus.PENDING_EVALUATION));

        MockHttpServletResponse response = mockMvc.perform(
                        signRequest(
                                APPLICATION_ID,
                                SUBJECT,
                                CIF,
                                "1.0",
                                OTP))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse();

        assertAuditFailure(response, output);
        assertThat(reload()).isEqualTo(before);
        assertThat(auditCount()).isZero();
        then(auditUseCase).should().record(any());
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldReturnSafe500AndKeepSignedRow_WhenVersionAuditFails(
            CapturedOutput output) throws Exception {
        seedApproved();
        signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        Mockito.clearInvocations(auditUseCase, otpVerifier);

        MockHttpServletResponse response = mockMvc.perform(
                        signRequest(
                                APPLICATION_ID,
                                SUBJECT,
                                CIF,
                                "1.00",
                                OTP))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse();

        assertAuditFailure(response, output);
        assertThat(reload()).isEqualTo(signed);
        assertThat(auditCount()).isZero();
        then(auditUseCase).should().record(any());
        then(otpVerifier).shouldHaveNoInteractions();
    }

    private void assertAuditFailure(
            MockHttpServletResponse response,
            CapturedOutput output) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                response.getContentAsString(),
                ApiErrorResponse.class);
        assertThat(body.error().code())
                .isEqualTo("INTERNAL_PROCESSING_ERROR");
        assertThat(body.error().message())
                .isEqualTo("The system cannot process the request.");
        assertThat(body.error().retryable()).isTrue();
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID.toString());
        assertThat(response.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID.toString());

        assertNoSensitiveText(response.getContentAsString());
        assertNoSensitiveText(output.getAll());
        assertThat(output.getAll())
                .doesNotContain(
                        "operation=SECURITY_AUDIT outcome=RECORDED");
    }

    /**
     * Checks a boolean so assertion output never prints private fixtures.
     */
    private static void assertNoSensitiveText(String text) {
        boolean found = List.of(
                        PRIVATE_FAILURE,
                        SUBJECT,
                        CIF,
                        OTP,
                        OTHER_SUBJECT,
                        OTHER_CIF)
                .stream()
                .anyMatch(text::contains);
        assertThat(found)
                .as("Private audit failure data must stay hidden")
                .isFalse();
    }
}
