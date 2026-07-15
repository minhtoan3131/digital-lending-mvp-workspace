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
 * Provides the CRM wire contract used by the BFF Dashboard.
 *
 * <p>The fixtures are deterministic and read-only. Provider calls are written
 * to the Simulator journal without raw request headers or customer data.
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

    public CrmCustomerRecordController(
            SimulatorCallJournalWriter journalWriter,
            SimulatorFaultProfileService faultProfileService
    ) {
        this.journalWriter = journalWriter;
        this.faultProfileService = faultProfileService;
    }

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

    private boolean isCrmUnavailable() {
        return faultProfileService.show().activeProfile()
                == SimulatorFaultProfile.CRM_UNAVAILABLE;
    }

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
