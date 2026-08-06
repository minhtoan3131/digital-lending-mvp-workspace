package com.digitalbank.lending.simulator.cic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorRandomPortIT;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Proves that CIC_TIMEOUT is a real HTTP deadline and keeps one journal row.
 */
class CicTimeoutIT extends AbstractSimulatorRandomPortIT {

    @LocalServerPort
    private int serverPort;

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @Autowired
    private SimulatorCallJournalService journalService;

    @Test
    void cic_ShouldExceedClientDeadlineAndKeepJournal_WhenTimeoutProfileIsActive() {
        faultProfileService.set("CIC_TIMEOUT");
        HttpRequest request = request(Duration.ofMillis(500));

        assertThatThrownBy(() -> HttpClient.newHttpClient().send(
                request,
                HttpResponse.BodyHandlers.ofString()
        )).isInstanceOf(HttpTimeoutException.class);

        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.callName()).isEqualTo("CIC_INQUIRY");
                    assertThat(entry.resultStatus()).isEqualTo("TECHNICAL_UNCERTAINTY");
                    assertThat(entry.detail()).isEqualTo("CIC_TIMEOUT");
                });
    }

    @Test
    void cic_ShouldRestoreBaselineResponse_WhenProfileIsReset() throws Exception {
        faultProfileService.set("CIC_TIMEOUT");
        faultProfileService.reset();

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                request(Duration.ofSeconds(2)),
                HttpResponse.BodyHandlers.ofString()
        );

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.callName()).isEqualTo("CIC_INQUIRY");
                    assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
                    assertThat(entry.detail()).isEqualTo("BASELINE_ELIGIBLE");
                });
    }

    private HttpRequest request(Duration timeout) {
        return HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + serverPort
                                + "/simulator/v1/cic/credit-reports"
                ))
                .timeout(timeout)
                .header("Authorization", "Bearer saga-cic-token")
                .header("X-Correlation-ID", "11111111-1111-4111-8111-111111111111")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {
                          "inquiryRequestId": "UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-CIC",
                          "applicationReference": "dc922f8f-e9b8-46e9-99a8-b632058a1c18",
                          "customerReference": "CIF000001"
                        }
                        """))
                .build();
    }
}

