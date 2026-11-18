package com.digitalbank.lending.saga.loanapplication.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletResponse;

/** Protects neutral ownership failures and side-effect-free rejection paths on real PostgreSQL. */
class ContractSigningSafetyIT extends AbstractContractSigningIT {

    /** IDs belonging to another owner and missing IDs must have the same external error shape. */
    @ParameterizedTest(name = "ownership case {index}")
    @MethodSource("unownedContexts")
    void request_ShouldReturnNeutral404WithoutOtpOrWrite_WhenOwnershipDoesNotMatch(
            UUID requestedId,
            String subject,
            String cif) throws Exception {
        LoanApplicationData owned = seedApproved();
        LoanApplicationData other = store.insert(application(
                OTHER_ID, OTHER_SUBJECT, OTHER_CIF, LoanApplicationStatus.APPROVED));
        var read = mockMvc.perform(readRequest(requestedId, subject, cif))
                .andExpect(status().isNotFound()).andReturn().getResponse();
        var sign = mockMvc.perform(signRequest(requestedId, subject, cif, "1.0", OTP))
                .andExpect(status().isNotFound()).andReturn().getResponse();

        ApiErrorResponse.ApiError readError = assertError(read, "RESOURCE_NOT_FOUND", false);
        ApiErrorResponse.ApiError signError = assertError(sign, "RESOURCE_NOT_FOUND", false);
        assertThat(readError).isEqualTo(signError);
        assertThat(readError.message()).isEqualTo("The requested resource was not found.");
        then(otpVerifier).shouldHaveNoInteractions();
        assertThat(reload()).isEqualTo(owned);
        assertThat(store.findById(OTHER_ID).orElseThrow()).isEqualTo(other);
        assertThat(store.count()).isEqualTo(2);
    }

    static Stream<Arguments> unownedContexts() {
        return Stream.of(
                Arguments.of(OTHER_ID, SUBJECT, CIF),
                Arguments.of(APPLICATION_ID, OTHER_SUBJECT, CIF),
                Arguments.of(APPLICATION_ID, SUBJECT, OTHER_CIF),
                Arguments.of(APPLICATION_ID, OTHER_SUBJECT, OTHER_CIF),
                Arguments.of(MISSING_ID, SUBJECT, CIF));
    }

    @Test
    void get_ShouldLeaveTheWholeRowUnchanged_WhenOwnerReadsApplication() throws Exception {
        LoanApplicationData before = seedApproved();
        mockMvc.perform(readRequest(APPLICATION_ID, SUBJECT, CIF)).andExpect(status().isOk());
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "state case {index}")
    @EnumSource(value = LoanApplicationStatus.class,
            names = {"PENDING_EVALUATION", "MANUAL_REVIEW", "REJECTED"})
    void sign_ShouldRejectBeforeOtpAndWrite_WhenApplicationIsNotApproved(
            LoanApplicationStatus state) throws Exception {
        LoanApplicationData before = store.insert(application(APPLICATION_ID, SUBJECT, CIF, state));
        var response = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", OTP))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertError(response, "APPLICATION_STATE_CONFLICT", false);
        assertThat(reload()).isEqualTo(before);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldLeaveApprovedRowUnchanged_WhenOtpIsRejected() throws Exception {
        LoanApplicationData before = seedApproved();
        given(otpVerifier.verify(anyString())).willReturn(false);
        var response = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", OTP))
                .andExpect(status().isUnprocessableEntity()).andReturn().getResponse();
        assertError(response, "OTP_VERIFICATION_FAILED", false);
        assertThat(reload()).isEqualTo(before);
    }

    @Test
    void sign_ShouldLeaveApprovedRowUnchanged_WhenOtpIsUnavailable() throws Exception {
        LoanApplicationData before = seedApproved();
        given(otpVerifier.verify(anyString()))
                .willThrow(new ContractOtpVerificationUnavailableException());
        var response = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", OTP))
                .andExpect(status().isServiceUnavailable()).andReturn().getResponse();
        assertError(response, "SERVICE_TEMPORARILY_UNAVAILABLE", true);
        assertThat(reload()).isEqualTo(before);
    }

    /**
     * A persisted signature is replayed without OTP. Another version cannot overwrite it.
     */
    @Test
    void sign_ShouldKeepOriginalRow_WhenAlreadySigned() throws Exception {
        LoanApplicationData before = seedApproved();
        var first = signUseCase.sign(command("1.0"));
        LoanApplicationData signed = reload();
        assertThat(signed.version()).isEqualTo(before.version() + 1);
        org.mockito.Mockito.clearInvocations(otpVerifier);

        mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "000000"))
                .andExpect(status().isOk());
        assertThat(reload()).isEqualTo(signed);
        assertThat(reload().contractSignedAt()).isEqualTo(first.contractSignedAt());
        var different = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.00", OTP))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertError(different, "APPLICATION_STATE_CONFLICT", false);
        assertThat(reload()).isEqualTo(signed);
        then(otpVerifier).shouldHaveNoInteractions();
    }

    /** The deployed test schema must not add OTP storage or signature history tables. */
    @Test
    void database_ShouldContainNoOtpStorage_WhenMigrationsHaveCompleted() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                """, String.class);
        assertThat(tables).containsExactlyInAnyOrder(
                "persistence_probe",
                "loan_application",
                "loan_document_reference",
                "idempotency_record",
                "underwriting_execution",
                "security_audit_event",
                "disbursement_transaction",
                "flyway_schema_history");
        Integer otpColumns = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND lower(column_name) LIKE '%otp%'
                """, Integer.class);
        assertThat(otpColumns).isZero();
    }

    private ApiErrorResponse.ApiError assertError(
            MockHttpServletResponse response,
            String code,
            boolean retryable) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                response.getContentAsString(), ApiErrorResponse.class);
        assertThat(body.error().code()).isEqualTo(code);
        assertThat(body.error().retryable()).isEqualTo(retryable);
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId()).isEqualTo(CORRELATION_ID.toString());
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID.toString());
        return body.error();
    }
}
