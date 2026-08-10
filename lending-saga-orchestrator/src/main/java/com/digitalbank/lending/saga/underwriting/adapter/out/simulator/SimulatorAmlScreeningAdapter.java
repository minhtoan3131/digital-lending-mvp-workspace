package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.underwriting.application.port.out.ScreenAmlPort;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingProviderContext;
import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import org.springframework.stereotype.Component;

/**
 * Calls the Simulator AML endpoint and converts provider-specific screening
 * fields into the canonical AML assessment used by the underwriting core.
 */
@Component
public final class SimulatorAmlScreeningAdapter implements ScreenAmlPort {

    private static final String PATH = "/simulator/v1/aml/screening-cases";

    private final SimulatorRestWireClient wireClient;

    public SimulatorAmlScreeningAdapter(SimulatorRestWireClient wireClient) {
        this.wireClient = wireClient;
    }

    @Override
    public AmlAssessment screen(UnderwritingProviderContext context) {
        String operationReference = StableProviderOperationReference.forStep(
                context.underwritingExecutionId(),
                "AML");
        AmlWireRequest request = new AmlWireRequest(
                operationReference,
                context.loanApplicationId().toString(),
                context.customerReference());

        try {
            AmlWireResponse response = wireClient.post(
                    PATH,
                    ServiceTokenOperation.AML,
                    context.correlationId(),
                    request,
                    AmlWireResponse.class);
            return map(response, operationReference);
        } catch (SimulatorProviderUncertaintyException exception) {
            return AmlAssessment.UNCERTAIN;
        }
    }

    private static AmlAssessment map(AmlWireResponse response, String operationReference) {
        if (!("AML-" + operationReference).equals(response.screeningCaseId())
                || !"COMPLETED".equals(response.screeningStatus())) {
            return AmlAssessment.UNCERTAIN;
        }
        return switch (response.matchGrade()) {
            case "NO_MATERIAL_MATCH" -> AmlAssessment.CLEAR;
            case "HARD_HIT" -> AmlAssessment.REJECT;
            case null, default -> AmlAssessment.UNCERTAIN;
        };
    }

    private record AmlWireRequest(
            String screeningRequestId,
            String applicationReference,
            String customerReference) {
    }

    private record AmlWireResponse(
            String screeningCaseId,
            String screeningStatus,
            String matchGrade) {
    }
}
