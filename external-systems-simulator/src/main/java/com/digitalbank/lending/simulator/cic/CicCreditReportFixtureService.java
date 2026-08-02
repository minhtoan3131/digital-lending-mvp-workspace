package com.digitalbank.lending.simulator.cic;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Returns the deterministic CIC baseline and records the accepted call.
 */
@Service
public class CicCreditReportFixtureService {

    private final SimulatorCallJournalWriter journalWriter;

    public CicCreditReportFixtureService(SimulatorCallJournalWriter journalWriter) {
        this.journalWriter = journalWriter;
    }

    public CicCreditReportResponse createReport(
            CicCreditReportRequest request,
            UUID correlationId
    ) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "CIC_INQUIRY",
                correlationId,
                request.inquiryRequestId(),
                "SUCCESS",
                "BASELINE_ELIGIBLE"
        ));
        return CicCreditReportResponse.eligible(request);
    }
}

