package com.digitalbank.lending.simulator.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorRandomPortIT;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.platform.runtime.SimulatorCoreProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Protects the unknown outcome fault: Core saves a transfer before it waits, answers the
 * transfer late, names the fault in the journal and still answers a status read at once.
 */
class CoreUnknownOutcomeIT extends AbstractSimulatorRandomPortIT {

    private static final String PATH = "/simulator/v1/core/transactions";
    private static final String CLIENT_TRANSACTION_REF = "6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10";
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final String BODY = """
            {
              "clientTransactionRef": "%s",
              "creditAccountRef": "ACC-000001",
              "transactionAmount": 50000000,
              "currencyCode": "704"
            }
            """.formatted(CLIENT_TRANSACTION_REF);

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @LocalServerPort
    private int serverPort;

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @Autowired
    private SimulatorCoreProperties properties;

    @Test
    void disburse_ShouldCommitBeforeAnswering_WhenUnknownOutcomeIsActive() throws Exception {
        faultProfileService.set("CORE_UNKNOWN_OUTCOME");
        long startedAt = System.nanoTime();

        CompletableFuture<HttpResponse<String>> transfer =
                httpClient.sendAsync(transferRequest(), HttpResponse.BodyHandlers.ofString());
        awaitStoredTransaction();
        HttpResponse<String> status = send(statusRequest());

        // The transfer is still waiting, so the status read did not wait for the delay.
        assertThat(transfer).isNotDone();
        assertThat(status.statusCode()).isEqualTo(200);
        assertThat(status.body()).contains("\"transactionStatus\":\"BOOKED\"");

        HttpResponse<String> answer = transfer.get(REQUEST_TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).isEqualTo(status.body());
        assertThat(elapsedSince(startedAt))
                .isGreaterThanOrEqualTo(properties.unknownOutcomeDelay());
    }

    @Test
    void disburse_ShouldWaitAndNameFaultInJournal_WhenReferenceIsRepeatedDuringFault()
            throws Exception {
        faultProfileService.set("CORE_UNKNOWN_OUTCOME");
        send(transferRequest());
        long startedAt = System.nanoTime();

        HttpResponse<String> replay = send(transferRequest());

        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(elapsedSince(startedAt))
                .isGreaterThanOrEqualTo(properties.unknownOutcomeDelay());
        assertThat(journalDetails("SUCCESS"))
                .containsExactly("Core transaction was booked (CORE_UNKNOWN_OUTCOME)");
        assertThat(journalDetails("REPLAYED"))
                .containsExactly("Stored core transaction was returned (CORE_UNKNOWN_OUTCOME)");
    }

    @Test
    void disburse_ShouldKeepPlainJournalDetail_WhenNoFaultIsActive() throws Exception {
        send(transferRequest());

        send(transferRequest());

        assertThat(journalDetails("SUCCESS")).containsExactly("Core transaction was booked");
        assertThat(journalDetails("REPLAYED"))
                .containsExactly("Stored core transaction was returned");
    }

    // This is a real wait. The test needs the moment when the transfer is saved but not answered.
    private void awaitStoredTransaction() throws InterruptedException {
        long deadline = System.nanoTime() + REQUEST_TIMEOUT.toNanos();
        while (transactionCount() == 0) {
            assertThat(System.nanoTime()).isLessThan(deadline);
            Thread.sleep(10);
        }
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest transferRequest() {
        return request(PATH, "saga-core-disburse-token")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(BODY))
                .build();
    }

    private HttpRequest statusRequest() {
        return request(PATH + "/" + CLIENT_TRANSACTION_REF, "saga-core-status-token")
                .GET()
                .build();
    }

    private HttpRequest.Builder request(String path, String token) {
        return HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + serverPort + path))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("X-Correlation-ID", CORRELATION_ID);
    }

    private static Duration elapsedSince(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt);
    }

    private int transactionCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);
        return count == null ? 0 : count;
    }

    private List<String> journalDetails(String resultStatus) {
        return jdbcTemplate.queryForList(
                "SELECT detail FROM simulator_call_journal "
                        + "WHERE call_name = 'CORE_POST' AND result_status = ?",
                String.class,
                resultStatus);
    }
}
