package com.digitalbank.lending.simulator.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.BDDMockito.willReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionOutcomeWriter;
import com.digitalbank.lending.simulator.platform.persistence.core.CoreTransactionStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects the core transaction endpoints: one stored transaction for each reference, a stored
 * transaction before the response, a status answer built from that transaction, and no write for
 * an invalid request.
 */
@AutoConfigureMockMvc
class CoreDisbursementControllerIT extends AbstractSimulatorSpringBootIT {

    private static final String PATH = "/simulator/v1/core/transactions";
    private static final String TOKEN = "saga-core-disburse-token";
    private static final String STATUS_TOKEN = "saga-core-status-token";
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String STATUS_CORRELATION_ID = "22222222-2222-4222-8222-222222222222";
    private static final UUID CLIENT_TRANSACTION_REF =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CoreTransactionOutcomeWriter outcomeWriter;

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @MockitoSpyBean
    private CoreTransactionStore store;

    @Test
    void disburse_ShouldStoreBookedTransactionAndJournalSuccess_WhenReferenceIsNew()
            throws Exception {
        MvcResult result = perform(CORRELATION_ID, validBody(50_000_000L));

        JsonNode body = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(body.size()).isEqualTo(4);
        assertThat(body.path("clientTransactionRef").asText())
                .isEqualTo(CLIENT_TRANSACTION_REF.toString());
        assertThat(body.path("hostTransactionId").asText()).matches("CORE-[0-9a-f]{16}");
        assertThat(body.path("transactionStatus").asText()).isEqualTo("BOOKED");
        assertThat(body.path("bookedAt").asText()).isNotBlank();

        var row = jdbcTemplate.queryForMap(
                "SELECT host_transaction_id, transaction_status, transaction_amount, currency_code "
                        + "FROM simulator_core_transaction WHERE client_transaction_ref = ?",
                CLIENT_TRANSACTION_REF);
        assertThat(row.get("host_transaction_id")).isEqualTo(body.path("hostTransactionId").asText());
        assertThat(row.get("transaction_status")).isEqualTo("BOOKED");
        assertThat(row.get("transaction_amount")).isEqualTo(50_000_000L);
        assertThat(row.get("currency_code")).isEqualTo("704");
        assertThat(journalStatuses()).containsExactly("SUCCESS");
    }

    /**
     * A final rejection is durable and remains the outcome after the fault is turned off.
     */
    @Test
    void core_ShouldStoreAndReplayRejection_WhenNewTransferIsRejected() throws Exception {
        faultProfileService.set("CORE_REJECTED");

        MvcResult first = perform(CORRELATION_ID, validBody(50_000_000L));

        JsonNode body = json(first);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(body.size()).isEqualTo(4);
        assertThat(body.path("clientTransactionRef").asText())
                .isEqualTo(CLIENT_TRANSACTION_REF.toString());
        assertThat(body.path("transactionStatus").asText()).isEqualTo("REJECTED");
        assertThat(body.path("rejectionCode").asText()).isEqualTo("ACCOUNT_CLOSED");
        assertThat(body.path("rejectedAt").asText()).isNotBlank();
        assertThat(body.has("hostTransactionId")).isFalse();
        assertThat(body.has("bookedAt")).isFalse();

        faultProfileService.set("NONE");
        MvcResult replay = perform(CORRELATION_ID, validBody(1_000L));
        MvcResult status = performFind(CLIENT_TRANSACTION_REF.toString(), STATUS_CORRELATION_ID);

        assertThat(replay.getResponse().getStatus()).isEqualTo(200);
        assertThat(status.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(replay)).isEqualTo(body);
        assertThat(json(status)).isEqualTo(body);
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(storedAmount()).isEqualTo(50_000_000L);
        assertThat(jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal WHERE call_name = 'CORE_POST'",
                String.class)).containsExactlyInAnyOrder("REJECTED", "REPLAYED");
        assertThat(statusJournalRows()).containsExactly(
                STATUS_CORRELATION_ID + " " + CLIENT_TRANSACTION_REF + " SUCCESS");
    }

    @Test
    void disburse_ShouldReturnFirstTransaction_WhenReferenceIsRepeatedWithAnotherAmount()
            throws Exception {
        MvcResult first = perform(CORRELATION_ID, validBody(50_000_000L));

        faultProfileService.set("CORE_REJECTED");
        MvcResult second = perform(CORRELATION_ID, validBody(1_000L));

        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(second)).isEqualTo(json(first));
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(storedAmount()).isEqualTo(50_000_000L);
        assertThat(journalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    @Test
    void disburse_ShouldReturnStoredTransaction_WhenAnotherCallSavedAfterTheLookup()
            throws Exception {
        CoreTransaction saved = CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF);
        outcomeWriter.record(saved, UUID.fromString(CORRELATION_ID), false);
        willReturn(Optional.empty()).willCallRealMethod()
                .given(store).findByClientTransactionRef(CLIENT_TRANSACTION_REF);

        MvcResult result = perform(CORRELATION_ID, validBody(1_000L));

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(result).path("hostTransactionId").asText())
                .isEqualTo(saved.hostTransactionId());
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(storedAmount()).isEqualTo(saved.transactionAmount());
        assertThat(journalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void disburse_ShouldReturnInvalidRequestAndWriteNothing_WhenRequestBreaksContract(
            String name, String correlationId, String body) throws Exception {
        MvcResult result = perform(correlationId, body);

        JsonNode error = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(error.size()).isEqualTo(1);
        assertThat(error.path("errorCode").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(transactionCount()).isZero();
        assertThat(journalStatuses()).isEmpty();
    }

    private static Stream<Arguments> invalidRequests() {
        String ref = quote(CLIENT_TRANSACTION_REF.toString());
        String account = quote("ACC-000001");
        return Stream.of(
                arguments("correlation header is missing", null, validBody(1_000L)),
                arguments("correlation header is not a UUID", "not-a-uuid", validBody(1_000L)),
                arguments("reference is not a UUID", CORRELATION_ID,
                        body(quote("not-a-uuid"), account, "1000", quote("704"))),
                arguments("reference is missing", CORRELATION_ID,
                        body("null", account, "1000", quote("704"))),
                arguments("account is missing", CORRELATION_ID,
                        body(ref, "null", "1000", quote("704"))),
                arguments("account is blank", CORRELATION_ID,
                        body(ref, quote("  "), "1000", quote("704"))),
                arguments("account is too long", CORRELATION_ID,
                        body(ref, quote("A".repeat(65)), "1000", quote("704"))),
                arguments("amount is zero", CORRELATION_ID,
                        body(ref, account, "0", quote("704"))),
                arguments("amount is negative", CORRELATION_ID,
                        body(ref, account, "-1", quote("704"))),
                arguments("amount is missing", CORRELATION_ID,
                        body(ref, account, "null", quote("704"))),
                arguments("currency is not 704", CORRELATION_ID,
                        body(ref, account, "1000", quote("840"))),
                arguments("currency is missing", CORRELATION_ID,
                        body(ref, account, "1000", "null")),
                arguments("body is not JSON", CORRELATION_ID, "{"));
    }

    @Test
    void findTransaction_ShouldReturnBookedTransactionAndJournalSuccess_WhenReferenceIsStored()
            throws Exception {
        MvcResult booked = perform(CORRELATION_ID, validBody(50_000_000L));

        MvcResult result = performFind(CLIENT_TRANSACTION_REF.toString(), STATUS_CORRELATION_ID);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(result)).isEqualTo(json(booked));
        assertThat(statusJournalRows()).containsExactly(
                STATUS_CORRELATION_ID + " " + CLIENT_TRANSACTION_REF + " SUCCESS");
    }

    @Test
    void findTransaction_ShouldReturnNotFoundAndJournalNotFound_WhenReferenceIsUnknown()
            throws Exception {
        MvcResult result = performFind(CLIENT_TRANSACTION_REF.toString(), STATUS_CORRELATION_ID);

        JsonNode error = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(error.size()).isEqualTo(1);
        assertThat(error.path("errorCode").asText()).isEqualTo("TRANSACTION_NOT_FOUND");
        assertThat(transactionCount()).isZero();
        assertThat(statusJournalRows()).containsExactly(
                STATUS_CORRELATION_ID + " " + CLIENT_TRANSACTION_REF + " NOT_FOUND");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFindRequests")
    void findTransaction_ShouldReturnInvalidRequestAndWriteNothing_WhenRequestBreaksContract(
            String name, String reference, String correlationId) throws Exception {
        MvcResult result = performFind(reference, correlationId);

        JsonNode error = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(error.size()).isEqualTo(1);
        assertThat(error.path("errorCode").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(journalStatuses()).isEmpty();
    }

    private static Stream<Arguments> invalidFindRequests() {
        String ref = CLIENT_TRANSACTION_REF.toString();
        return Stream.of(
                arguments("reference is not a UUID", "not-a-uuid", STATUS_CORRELATION_ID),
                arguments("correlation header is missing", ref, null),
                arguments("correlation header is not a UUID", ref, "not-a-uuid"));
    }

    private MvcResult performFind(String reference, String correlationId) throws Exception {
        MockHttpServletRequestBuilder request = get(PATH + "/{reference}", reference)
                .accept(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + STATUS_TOKEN);
        if (correlationId != null) {
            request.header("X-Correlation-ID", correlationId);
        }
        return mockMvc.perform(request).andReturn();
    }

    private MvcResult perform(String correlationId, String body) throws Exception {
        MockHttpServletRequestBuilder request = post(PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .content(body);
        if (correlationId != null) {
            request.header("X-Correlation-ID", correlationId);
        }
        return mockMvc.perform(request).andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static String validBody(long amount) {
        return body(
                quote(CLIENT_TRANSACTION_REF.toString()),
                quote("ACC-000001"),
                String.valueOf(amount),
                quote("704"));
    }

    private static String body(String ref, String account, String amount, String currency) {
        return """
                {
                  "clientTransactionRef": %s,
                  "creditAccountRef": %s,
                  "transactionAmount": %s,
                  "currencyCode": %s
                }
                """.formatted(ref, account, amount, currency);
    }

    private static String quote(String value) {
        return "\"" + value + "\"";
    }

    private int transactionCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);
        return count == null ? 0 : count;
    }

    private long storedAmount() {
        Long amount = jdbcTemplate.queryForObject(
                "SELECT transaction_amount FROM simulator_core_transaction", Long.class);
        return amount == null ? 0L : amount;
    }

    private List<String> journalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal", String.class);
    }

    private List<String> statusJournalRows() {
        return jdbcTemplate.queryForList(
                "SELECT concat_ws(' ', correlation_id, operation_id, result_status) "
                        + "FROM simulator_call_journal WHERE call_name = 'CORE_STATUS_GET'",
                String.class);
    }
}
