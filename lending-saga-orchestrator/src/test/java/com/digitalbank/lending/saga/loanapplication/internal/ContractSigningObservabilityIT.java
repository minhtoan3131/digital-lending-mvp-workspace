package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.loanapplication.adapter.out.otp.ContractOtpVerificationProperties;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Protects safe outcome logs, commit ordering, and the private OTP surface.
 * Privacy assertions check booleans so a failing test does not print secrets.
 */
@ExtendWith(OutputCaptureExtension.class)
class ContractSigningObservabilityIT extends AbstractContractSigningIT {

    private static final String PRESENTED_OTP = "643219";
    private static final String PRIVATE_FAILURE = "PRIVATE_EXCEPTION_MARKER";
    private static final String PRIVATE_TOKEN = "PRIVATE_TOKEN_MARKER";

    @MockitoSpyBean
    LoanApplicationStore observedStore;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    ContractOtpVerificationProperties otpProperties;

    @Test
    void operation_ShouldLogSafeSuccessAndReplay_WhenPersistedResultIsAvailable(
            CapturedOutput output) throws Exception {
        seedApproved();
        mockMvc.perform(readRequest(APPLICATION_ID, SUBJECT, CIF)).andExpect(status().isOk());
        mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", PRESENTED_OTP))
                .andExpect(status().isOk());
        LoanApplicationData signed = reload();
        mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "000000"))
                .andExpect(status().isOk());
        mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.00", PRESENTED_OTP))
                .andExpect(status().isConflict());
        mockMvc.perform(readRequest(MISSING_ID, SUBJECT, CIF)).andExpect(status().isNotFound());

        assertThat(reload()).isEqualTo(signed);
        assertThat(output.getAll().contains("operation=READ_APPLICATION outcome=SUCCESS")).isTrue();
        assertThat(output.getAll().contains("operation=READ_APPLICATION outcome=NOT_FOUND"))
                .isTrue();
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=SUCCESS")).isTrue();
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=REPLAY")).isTrue();
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=STATE_CONFLICT"))
                .isTrue();
        assertThat(output.getAll().contains("correlationId=" + CORRELATION_ID)).isTrue();
        assertNoSensitiveText(output.getAll());
    }

    /**
     * Simulates a stale unsigned snapshot while PostgreSQL holds the winning signature.
     */
    @Test
    void sign_ShouldLogReplayNotSuccess_WhenAnotherSignatureWasCommittedAfterInitialRead(
            CapturedOutput output) {
        LoanApplicationData unsigned = seedApproved();
        signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        int start = output.getAll().length();
        willReturn(Optional.of(unsigned)).willCallRealMethod().given(observedStore)
                .findOwnedById(eq(APPLICATION_ID), eq(SUBJECT), eq(CIF));

        var result = signUseCase.sign(command("1.0"));
        assertThat(result.contractSignedAt()).isEqualTo(signed.contractSignedAt());
        assertThat(reload()).isEqualTo(signed);
        String latest = output.getAll().substring(start);
        assertThat(latest.contains("operation=SIGN_CONTRACT outcome=REPLAY")).isTrue();
        assertThat(latest.contains("operation=SIGN_CONTRACT outcome=SUCCESS")).isFalse();
        assertNoSensitiveText(latest);
    }

    @Test
    void sign_ShouldLogNoSuccessOrPrivateException_WhenReloadRollsBack(CapturedOutput output)
            throws Exception {
        LoanApplicationData before = seedApproved();
        AtomicInteger reads = new AtomicInteger();
        willAnswer(invocation -> {
            if (reads.incrementAndGet() == 2) {
                throw new DataAccessResourceFailureException(
                        PRIVATE_FAILURE + PRESENTED_OTP + SUBJECT + CIF + PRIVATE_TOKEN);
            }
            return invocation.callRealMethod();
        }).given(observedStore).findOwnedById(eq(APPLICATION_ID), eq(SUBJECT), eq(CIF));

        var response = mockMvc.perform(
                        signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", PRESENTED_OTP))
                .andExpect(status().isInternalServerError()).andReturn().getResponse();
        assertThat(reload()).isEqualTo(before);
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=UNAVAILABLE"))
                .isTrue();
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=SUCCESS")).isFalse();
        assertNoSensitiveText(output.getAll());
        assertNoSensitiveText(response.getContentAsString());
    }

    @Test
    void sign_ShouldLogSafeOtpFailures_WhenVerificationRejectsOrIsUnavailable(CapturedOutput output)
            throws Exception {
        LoanApplicationData before = seedApproved();
        given(otpVerifier.verify(anyString())).willReturn(false);
        var rejected = mockMvc.perform(
                        signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", PRESENTED_OTP))
                .andExpect(status().isUnprocessableEntity()).andReturn().getResponse();
        given(otpVerifier.verify(anyString()))
                .willThrow(new ContractOtpVerificationUnavailableException());
        var unavailable = mockMvc.perform(
                        signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", PRESENTED_OTP))
                .andExpect(status().isServiceUnavailable()).andReturn().getResponse();
        assertThat(reload()).isEqualTo(before);
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=OTP_FAILED")).isTrue();
        assertThat(output.getAll().contains("operation=SIGN_CONTRACT outcome=UNAVAILABLE"))
                .isTrue();
        assertNoSensitiveText(output.getAll());
        assertNoSensitiveText(rejected.getContentAsString());
        assertNoSensitiveText(unavailable.getContentAsString());
    }

    @Test
    void get_ShouldLogSafeUnavailable_WhenStoreFails(CapturedOutput output) throws Exception {
        willThrow(new DataAccessResourceFailureException(PRIVATE_FAILURE + PRESENTED_OTP))
                .given(observedStore).findOwnedById(eq(APPLICATION_ID), eq(SUBJECT), eq(CIF));
        var response = mockMvc.perform(readRequest(APPLICATION_ID, SUBJECT, CIF))
                .andExpect(status().isInternalServerError()).andReturn().getResponse();
        assertThat(output.getAll().contains("operation=READ_APPLICATION outcome=UNAVAILABLE"))
                .isTrue();
        assertNoSensitiveText(output.getAll());
        assertNoSensitiveText(response.getContentAsString());
    }

    /** An outer transaction would invalidate the OTP and post-commit logging contract. */
    @Test
    void sign_ShouldRejectCallerBeforeOtpOrWrite_WhenCallerHasTransaction() {
        LoanApplicationData before = seedApproved();
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> outer.executeWithoutResult(
                status -> signUseCase.sign(command("1.0"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Contract signing must start outside a transaction");
        then(otpVerifier).shouldHaveNoInteractions();
        assertThat(reload()).isEqualTo(before);
    }

    @Test
    void configuration_ShouldStayPrivate_WhenConfigurationEndpointsAreRequested() throws Exception {
        for (String path : List.of("/actuator/env", "/actuator/configprops")) {
            var response = mockMvc.perform(get(path).with(jwt().jwt(token -> token
                            .subject("service-account-lending-bff-gateway")
                            .audience(List.of("lending-saga-orchestrator"))
                            .claim("azp", "lending-bff-gateway")
                            .claim("scope", "lending.saga.invoke"))))
                    .andExpect(status().isForbidden()).andReturn().getResponse();
            assertNoSensitiveText(response.getContentAsString());
        }
        assertNoSensitiveText(otpProperties.toString());
        assertNoSensitiveText(command("1.0").toString());
    }

    /** Never include the scanned text or secret pattern in an assertion failure message. */
    private void assertNoSensitiveText(String text) {
        boolean found = List.of(PRESENTED_OTP, OTP, "000000", SUBJECT, CIF,
                PRIVATE_FAILURE, PRIVATE_TOKEN).stream().anyMatch(text::contains);
        String fixture = otpProperties.fixtureCode();
        found = found || (fixture != null && !fixture.isEmpty() && text.contains(fixture));
        assertThat(found).as("Sensitive data must not appear in this output").isFalse();
    }
}
