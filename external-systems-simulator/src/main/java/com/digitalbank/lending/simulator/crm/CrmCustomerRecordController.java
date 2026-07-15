package com.digitalbank.lending.simulator.crm;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provides the CRM customer-record contract used by the BFF Dashboard.
 *
 * <p>The controller returns deterministic, read-only fixtures. It also applies
 * the {@code CRM_UNAVAILABLE} fault profile and records each provider call in
 * the Simulator journal.
 *
 * <p>Journal records contain safe operation details and the correlation ID.
 * They do not contain raw authorization headers or customer records.
 */
@RestController
public final class CrmCustomerRecordController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final Map<String, CrmCustomerRecordResponse> FIXTURES = Map.of(
            "CIF000001",
            new CrmCustomerRecordResponse(
                    "CIF000001",
                    "INDIVIDUAL",
                    "Nguyễn Văn A",
                    "A",
                    "vi"
            )
    );

    private final SimulatorCallJournalWriter journalWriter;
    private final SimulatorFaultProfileService faultProfileService;

    /**
     * Creates the CRM Simulator controller.
     *
     * @param journalWriter the writer used to record provider calls
     * @param faultProfileService the service used to read the active fault profile
     */
    public CrmCustomerRecordController(
            SimulatorCallJournalWriter journalWriter,
            SimulatorFaultProfileService faultProfileService
    ) {
        this.journalWriter = journalWriter;
        this.faultProfileService = faultProfileService;
    }

    /**
     * Returns one CRM customer record fixture.
     *
     * <p>The endpoint returns {@code 503} when the CRM-unavailable profile is
     * active, {@code 404} when the fixture does not exist, and {@code 200}
     * with the active fixture otherwise.
     *
     * @param customerNo the customer number requested by the BFF
     * @param correlationId the correlation ID received from the BFF
     * @return the provider response for the selected scenario
     */
    @GetMapping("/simulator/v1/crm/customer-records/{customerNo}")
    public ResponseEntity<CrmCustomerRecordResponse> getCustomerRecord(
            @PathVariable String customerNo,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId
    ) {
        if (isCrmUnavailable()) {
            record(correlationId, "UNAVAILABLE", "crm unavailable fault profile active");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }

        CrmCustomerRecordResponse fixture = FIXTURES.get(customerNo);
        if (fixture == null) {
            record(correlationId, "NOT_FOUND", "customer record not found");
            return ResponseEntity.notFound().build();
        }

        record(correlationId, "SUCCESS", "active customer record returned");
        return ResponseEntity.ok(fixture);
    }

    /**
     * Checks whether the CRM-unavailable fault profile is active.
     *
     * @return {@code true} when CRM calls must return service unavailable
     */
    private boolean isCrmUnavailable() {
        return faultProfileService.show().activeProfile()
                == SimulatorFaultProfile.CRM_UNAVAILABLE;
    }

    /**
     * Records one safe CRM provider-call result.
     *
     * @param correlationId the correlation ID received from the BFF
     * @param resultStatus the safe provider result category
     * @param detail the safe journal detail
     */
    private void record(UUID correlationId, String resultStatus, String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CRM_GET",
                correlationId,
                null,
                resultStatus,
                detail
        ));
    }
}
