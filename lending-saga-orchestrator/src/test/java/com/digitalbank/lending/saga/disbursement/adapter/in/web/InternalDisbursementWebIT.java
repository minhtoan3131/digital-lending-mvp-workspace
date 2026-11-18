package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects the internal disbursement endpoint with the real security chain, the real use case and
 * PostgreSQL: who may call it, what a success and a replay return, and that a stranger cannot tell
 * a missing application from one that belongs to someone else.
 */
class InternalDisbursementWebIT extends AbstractSagaWebIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    private static final UUID MISSING_ID = UUID.fromString("99999999-9999-4999-8999-999999999999");
    private static final String SUBJECT = "customer-user-001";
    private static final String CIF = "CIF000001";
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String IDEMPOTENCY_KEY = "22222222-2222-4222-8222-222222222222";
    private static final String BODY = "{\"approvedAmount\":50000000}";

    @MockitoBean(name = "sagaJwtDecoder")
    private JwtDecoder jwtDecoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void confirm_ShouldReturnAcceptedAndSaveTicket_WhenApplicationIsApprovedAndSigned()
            throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);

        MockHttpServletResponse response = mockMvc.perform(
                        withBffToken(confirm(APPLICATION_ID, SUBJECT, CIF, BODY)))
                .andReturn().getResponse();

        JsonNode json = objectMapper.readTree(response.getContentAsString());
        UUID ticketId = jdbcTemplate.queryForObject(
                "SELECT id FROM disbursement_transaction WHERE loan_application_id = ?",
                UUID.class,
                APPLICATION_ID);
        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getHeader("X-Idempotency-Replayed")).isEqualTo("false");
        assertThat(response.getHeaders("X-Correlation-ID")).containsExactly(CORRELATION_ID);
        assertThat(json.at("/data/disbursementTransactionId").asText())
                .isEqualTo(ticketId.toString());
        assertThat(json.at("/data/applicationStatus").asText()).isEqualTo("DISBURSING");
        assertThat(json.at("/meta/idempotencyReplayed").asBoolean()).isFalse();
        assertThat(applicationStatus()).isEqualTo("DISBURSING");
    }

    @Test
    void confirm_ShouldReplayFirstAnswer_WhenSameRequestIsSentAgain() throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);
        MockHttpServletResponse first = mockMvc.perform(
                        withBffToken(confirm(APPLICATION_ID, SUBJECT, CIF, BODY)))
                .andReturn().getResponse();

        MockHttpServletResponse replay = mockMvc.perform(
                        withBffToken(confirm(APPLICATION_ID, SUBJECT, CIF, BODY)))
                .andReturn().getResponse();

        JsonNode firstJson = objectMapper.readTree(first.getContentAsString());
        JsonNode replayJson = objectMapper.readTree(replay.getContentAsString());
        assertThat(replay.getStatus()).isEqualTo(202);
        assertThat(replay.getHeader("X-Idempotency-Replayed")).isEqualTo("true");
        assertThat(replayJson.at("/meta/idempotencyReplayed").asBoolean()).isTrue();
        assertThat(replayJson.get("data")).isEqualTo(firstJson.get("data"));
        assertThat(count("disbursement_transaction")).isEqualTo(1);
    }

    /**
     * L8: a missing application and an application of another customer give the same status and
     * the same error. Only the second one writes an audit event.
     */
    @Test
    void confirm_ShouldReturnSameNotFoundError_WhenApplicationIsMissingOrOwnedByOther()
            throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);

        MockHttpServletResponse missing = mockMvc.perform(
                        withBffToken(confirm(MISSING_ID, SUBJECT, CIF, BODY)))
                .andReturn().getResponse();
        MockHttpServletResponse other = mockMvc.perform(withBffToken(
                        confirm(APPLICATION_ID, "customer-user-999", "CIF999999", BODY)))
                .andReturn().getResponse();

        assertThat(missing.getStatus()).isEqualTo(404);
        assertThat(other.getStatus()).isEqualTo(404);
        assertThat(objectMapper.readTree(other.getContentAsString()).get("error"))
                .isEqualTo(objectMapper.readTree(missing.getContentAsString()).get("error"));
        assertThat(count("security_audit_event")).isEqualTo(1);
        assertThat(count("disbursement_transaction")).isZero();
        assertThat(applicationStatus()).isEqualTo("APPROVED");
    }

    @Test
    void confirm_ShouldReturnInvalidConfirmationAndAudit_WhenAmountIsNotTheApprovedAmount()
            throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);

        MockHttpServletResponse response = mockMvc.perform(withBffToken(
                        confirm(APPLICATION_ID, SUBJECT, CIF, "{\"approvedAmount\":60000000}")))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(errorCode(response)).isEqualTo("DISBURSEMENT_CONFIRMATION_INVALID");
        assertThat(count("security_audit_event")).isEqualTo(1);
        assertThat(count("disbursement_transaction")).isZero();
        assertThat(count("idempotency_record")).isZero();
    }

    @Test
    void confirm_ShouldReturnUnauthorizedAndSaveNothing_WhenTokenIsMissing() throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);

        MockHttpServletResponse response = mockMvc.perform(
                        confirm(APPLICATION_ID, SUBJECT, CIF, BODY))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(errorCode(response)).isEqualTo("AUTHENTICATION_REQUIRED");
        assertNothingSaved();
    }

    @Test
    void confirm_ShouldReturnForbiddenAndSaveNothing_WhenTokenHasWrongScope() throws Exception {
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, APPLICATION_ID);

        MockHttpServletResponse response = mockMvc.perform(
                        withToken(confirm(APPLICATION_ID, SUBJECT, CIF, BODY),
                                "lending.dashboard.read"))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(errorCode(response)).isEqualTo("ACCESS_DENIED");
        assertNothingSaved();
    }

    private void assertNothingSaved() {
        assertThat(count("disbursement_transaction")).isZero();
        assertThat(count("idempotency_record")).isZero();
        assertThat(applicationStatus()).isEqualTo("APPROVED");
    }

    private static MockHttpServletRequestBuilder confirm(
            UUID applicationId,
            String subject,
            String cif,
            String body) {
        return post("/internal/v1/loan-applications/" + applicationId + "/disbursements")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Customer-Subject", subject)
                .header("X-Customer-Cif-Code", cif)
                .header("X-Idempotency-Key", IDEMPOTENCY_KEY)
                .header("X-Correlation-ID", CORRELATION_ID)
                .content(body);
    }

    private static MockHttpServletRequestBuilder withBffToken(
            MockHttpServletRequestBuilder request) {
        return withToken(request, "lending.saga.invoke");
    }

    private static MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request,
            String scope) {
        return request.with(jwt().jwt(builder -> builder
                .subject("service-account-lending-bff-gateway")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", scope)));
    }

    private String errorCode(MockHttpServletResponse response) throws Exception {
        return objectMapper.readTree(response.getContentAsString()).path("error").path("code")
                .asText();
    }

    private String applicationStatus() {
        return jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                APPLICATION_ID);
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
