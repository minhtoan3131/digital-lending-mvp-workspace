package com.digitalbank.lending.simulator.cic;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.runtime.SimulatorUnderwritingProperties;
import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Applies the CIC baseline or the CIC_TIMEOUT simulation.
 *
 * <p>For CIC_TIMEOUT the journal is committed before the delay. The caller may close the
 * connection at its deadline, but the evidence of the accepted call stays.</p>
 */
@Service
public class CicCreditReportFixtureService {

    private final SimulatorCallJournalWriter journalWriter;
    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorUnderwritingProperties properties;

    public CicCreditReportFixtureService(
            SimulatorCallJournalWriter journalWriter,
            SimulatorFaultProfileService faultProfileService,
            SimulatorUnderwritingProperties properties) {
        this.journalWriter = journalWriter;
        this.faultProfileService = faultProfileService;
        this.properties = properties;
    }

    public CicCreditReportResponse createReport(
            CicCreditReportRequest request,
            UUID correlationId) {
        if (isTimeoutActive()) {
            record(request, correlationId, "TECHNICAL_UNCERTAINTY", "CIC_TIMEOUT");
            delay(properties.cicTimeoutDelay());
            return CicCreditReportResponse.eligible(request);
        }

        record(request, correlationId, "SUCCESS", "BASELINE_ELIGIBLE");
        return CicCreditReportResponse.eligible(request);
    }

    private boolean isTimeoutActive() {
        return faultProfileService.show().activeProfile() == SimulatorFaultProfile.CIC_TIMEOUT;
    }

    private void record(
            CicCreditReportRequest request,
            UUID correlationId,
            String resultStatus,
            String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CIC_INQUIRY",
                correlationId,
                request.inquiryRequestId(),
                resultStatus,
                detail
        ));
    }

    private static void delay(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("CIC timeout simulation was interrupted", exception);
        }
    }
}

