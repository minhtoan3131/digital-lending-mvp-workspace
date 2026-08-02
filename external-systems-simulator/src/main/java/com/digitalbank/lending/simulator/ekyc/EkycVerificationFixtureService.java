package com.digitalbank.lending.simulator.ekyc;

import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Returns the deterministic eKYC baseline and records the accepted call.
 */
@Service
public class EkycVerificationFixtureService {

    private final SimulatorCallJournalWriter journalWriter;

    public EkycVerificationFixtureService(SimulatorCallJournalWriter journalWriter) {
        this.journalWriter = journalWriter;
    }

    public EkycVerificationResponse verify(
            EkycVerificationRequest request,
            UUID correlationId
    ) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "EKYC_VERIFY",
                correlationId,
                request.verificationRequestId(),
                "SUCCESS",
                "BASELINE_VERIFIED"
        ));
        return EkycVerificationResponse.verified(request);
    }
}
