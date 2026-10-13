package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Verifies internal HTTP behavior through real use cases and PostgreSQL.
 *
 * <p>Tests are not wrapped in a test transaction. Reloaded state must reflect
 * completed application transactions. The inherited base cleans the database
 * before each test, and the underwriting worker stays disabled in test mode.</p>
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class InternalLoanApplicationFlowWebIT extends AbstractSagaWebIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    private static final UUID MISSING_ID =
            UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final String SUBJECT = "customer-user-001";
    private static final String CIF = "CIF000001";
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final Instant CREATED_AT = Instant.parse("2026-08-21T03:00:00Z");

    @MockitoBean(name = "sagaJwtDecoder")
    private JwtDecoder jwtDecoder;

    @Autowired
    private LoanApplicationStore store;

    @Autowired
    private ObjectMapper objectMapper;

    /** Verifies the W0 state matrix and proves that read does not write. */
    @ParameterizedTest
    @EnumSource(value = LoanApplicationStatus.class, names = {
            "PENDING_EVALUATION", "MANUAL_REVIEW", "REJECTED", "APPROVED"
    })
    void get_ShouldReturnOwnedStateWithoutMutation_WhenApplicationExists(
            LoanApplicationStatus applicationStatus) throws Exception {
        LoanApplicationData before = store.insert(application(applicationStatus));
        var response = mockMvc.perform(authorized(get(path(APPLICATION_ID)), SUBJECT, CIF))
                .andExpect(status().isOk()).andReturn().getResponse();
        var view = objectMapper.readValue(
                response.getContentAsString(), InternalLoanApplicationResponse.class);
        assertThat(view.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(view.applicationStatus()).isEqualTo(applicationStatus.name());
        assertThat(view.approvedAmount()).isEqualTo(before.approvedAmount());
        assertThat(view.contractSigned()).isFalse();
        assertThat(view.disbursementTransactionId()).isNull();
        assertThat(response.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        assertThat(reload()).isEqualTo(before);
    }

    /** Proves one durable signature and a replay that preserves the whole row. */
    @Test
    void sign_ShouldPersistOnceAndReplay_WhenSameVersionIsSentAgain() throws Exception {
        LoanApplicationData before = store.insert(application(LoanApplicationStatus.APPROVED));
        var first = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "123456"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(first.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        var firstResult = objectMapper.readValue(
                first.getContentAsString(), InternalContractSignatureResponse.class);
        LoanApplicationData signed = reload();
        assertThat(signed.contractSigned()).isTrue();
        assertThat(signed.contractVersion()).isEqualTo("1.0");
        assertThat(signed.contractSignedAt()).isEqualTo(firstResult.contractSignedAt());
        assertThat(signed.version()).isEqualTo(before.version() + 1);
        assertThat(signed.applicationStatus()).isEqualTo(LoanApplicationStatus.APPROVED);
        assertThat(signed.approvedAmount()).isEqualTo(before.approvedAmount());

        // Replay is structurally valid but must not verify this different OTP again.
        var replay = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "000000"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(replay.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        var replayResult = objectMapper.readValue(
                replay.getContentAsString(), InternalContractSignatureResponse.class);
        assertThat(replayResult).isEqualTo(firstResult);
        assertThat(reload()).isEqualTo(signed);

        var read = mockMvc.perform(authorized(get(path(APPLICATION_ID)), SUBJECT, CIF))
                .andExpect(status().isOk()).andReturn().getResponse();
        var readResult = objectMapper.readValue(
                read.getContentAsString(), InternalLoanApplicationResponse.class);
        assertThat(readResult.contractSigned()).isTrue();
        assertThat(readResult.applicationStatus()).isEqualTo("APPROVED");
        assertThat(reload()).isEqualTo(signed);

        var conflict = mockMvc.perform(
                        signRequest(APPLICATION_ID, SUBJECT, CIF, "1.00", "123456"))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertThat(conflict.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        assertThat(error(conflict.getContentAsString()).error().code())
                .isEqualTo("APPLICATION_STATE_CONFLICT");
        assertThat(reload()).isEqualTo(signed);
    }

    /** A well-formed wrong OTP must not change an approved application. */
    @Test
    void sign_ShouldReturnOtpFailureWithoutMutation_WhenOtpIsWrong() throws Exception {
        LoanApplicationData before = store.insert(application(LoanApplicationStatus.APPROVED));
        var response = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "000000"))
                .andExpect(status().isUnprocessableEntity()).andReturn().getResponse();
        assertThat(error(response.getContentAsString()).error().code())
                .isEqualTo("OTP_VERIFICATION_FAILED");
        assertThat(reload()).isEqualTo(before);
    }

    @ParameterizedTest
    @EnumSource(value = LoanApplicationStatus.class, names = {
            "PENDING_EVALUATION", "MANUAL_REVIEW", "REJECTED"
    })
    void sign_ShouldReturnStateConflictWithoutMutation_WhenApplicationIsNotApproved(
            LoanApplicationStatus applicationStatus) throws Exception {
        LoanApplicationData before = store.insert(application(applicationStatus));
        var response = mockMvc.perform(signRequest(APPLICATION_ID, SUBJECT, CIF, "1.0", "123456"))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertThat(error(response.getContentAsString()).error().code())
                .isEqualTo("APPLICATION_STATE_CONFLICT");
        assertThat(reload()).isEqualTo(before);
    }

    /** Missing IDs and all ownership mismatches have the same neutral error data. */
    @Test
    void request_ShouldHideExistenceAndKeepState_WhenOwnershipDoesNotMatch() throws Exception {
        LoanApplicationData before = store.insert(application(LoanApplicationStatus.APPROVED));
        var missingRead = mockMvc.perform(authorized(get(path(MISSING_ID)), SUBJECT, CIF))
                .andExpect(status().isNotFound()).andReturn().getResponse();
        var expected = error(missingRead.getContentAsString()).error();
        assertThat(expected.code()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(expected.retryable()).isFalse();
        assertThat(expected.details()).isEmpty();

        List<String[]> identities = List.of(
                new String[]{"customer-user-999", CIF},
                new String[]{SUBJECT, "CIF999999"},
                new String[]{"customer-user-999", "CIF999999"});
        for (String[] identity : identities) {
            var read = mockMvc.perform(authorized(
                            get(path(APPLICATION_ID)), identity[0], identity[1]))
                    .andExpect(status().isNotFound()).andReturn().getResponse();
            var sign = mockMvc.perform(signRequest(
                            APPLICATION_ID, identity[0], identity[1], "1.0", "123456"))
                    .andExpect(status().isNotFound()).andReturn().getResponse();
            assertThat(error(read.getContentAsString()).error()).isEqualTo(expected);
            assertThat(error(sign.getContentAsString()).error()).isEqualTo(expected);
            assertThat(read.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
            assertThat(sign.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        }
        var missingSign = mockMvc.perform(signRequest(MISSING_ID, SUBJECT, CIF, "1.0", "123456"))
                .andExpect(status().isNotFound()).andReturn().getResponse();
        assertThat(error(missingSign.getContentAsString()).error()).isEqualTo(expected);
        assertThat(reload()).isEqualTo(before);
    }

    private ApiErrorResponse error(String body) throws Exception {
        var result = objectMapper.readValue(body, ApiErrorResponse.class);
        assertThat(result.meta().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(result.meta().timestamp()).isNotNull();
        return result;
    }

    private LoanApplicationData reload() {
        return store.findOwnedById(APPLICATION_ID, SUBJECT, CIF).orElseThrow();
    }

    private static String path(UUID applicationId) {
        return "/internal/v1/loan-applications/" + applicationId;
    }

    private static MockHttpServletRequestBuilder signRequest(
            UUID applicationId,
            String subject,
            String cif,
            String version,
            String otp) {
        String body = """
                {"contractVersion":"%s","otpCode":"%s"}
                """.formatted(version, otp);
        return authorized(post(path(applicationId) + "/contract-signatures"), subject, cif)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, String subject, String cif) {
        return request.header("X-Customer-Subject", subject)
                .header("X-Customer-Cif-Code", cif)
                .header("X-Correlation-ID", CORRELATION_ID)
                .with(jwt().jwt(builder -> builder
                        .subject("service-account-lending-bff-gateway")
                        .audience(List.of("lending-saga-orchestrator"))
                        .claim("azp", "lending-bff-gateway")
                        .claim("scope", "lending.saga.invoke")));
    }

    /** Seeds only valid canonical rows; it does not exercise the submit workflow. */
    private static LoanApplicationData application(LoanApplicationStatus status) {
        Long approvedAmount = status == LoanApplicationStatus.APPROVED ? 50_000_000L : null;
        return new LoanApplicationData(
                APPLICATION_ID, SUBJECT, CIF, "CONSUMER_CASH_LOAN_V1",
                50_000_000L, approvedAmount, "VND", 24, "Personal expenses", "ACC-000001",
                status, false, null, null, CREATED_AT, 0, CREATED_AT, CREATED_AT,
                List.of(new LoanDocumentReferenceData(
                        "DMS-OBJ-W3-001", LoanDocumentType.INCOME_PROOF, CREATED_AT)));
    }
}
