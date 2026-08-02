package com.digitalbank.lending.simulator.aml;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Applies deterministic AML fixtures and records one accepted provider call.
 *
 * <p>The service reads only technical Simulator state. It never reads Saga
 * data and never stores the customer reference in the journal.</p>
 */
@Service
public class AmlScreeningFixtureService {

    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorCallJournalWriter journalWriter;

    public AmlScreeningFixtureService(
            SimulatorFaultProfileService faultProfileService,
            SimulatorCallJournalWriter journalWriter
    ) {
        this.faultProfileService = faultProfileService;
        this.journalWriter = journalWriter;
    }

    public AmlScreeningResponse screen(AmlScreeningRequest request, UUID correlationId) {
        if (isHardHitActive()) {
            record(request, correlationId, "BUSINESS_REJECTED", "AML_HARD_HIT");
            return AmlScreeningResponse.hardHit(request);
        }

        record(request, correlationId, "SUCCESS", "BASELINE_CLEAR");
        return AmlScreeningResponse.clear(request);
    }

    private boolean isHardHitActive() {
        return faultProfileService.show().activeProfile() == SimulatorFaultProfile.AML_HARD_HIT;
    }

    private void record(
            AmlScreeningRequest request,
            UUID correlationId,
            String resultStatus,
            String detail
    ) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "AML_SCREEN",
                correlationId,
                request.screeningRequestId(),
                resultStatus,
                detail
        ));
    }
}

