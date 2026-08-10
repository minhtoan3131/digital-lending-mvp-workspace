package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.underwriting.application.port.out.LoadCreditAssessmentPort;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingProviderContext;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import org.springframework.stereotype.Component;

/**
 * Calls the Simulator CIC endpoint and converts provider report fields into
 * the canonical credit assessment used by the underwriting core.
 */
@Component
public final class SimulatorCreditAssessmentAdapter implements LoadCreditAssessmentPort {

    private static final String PATH = "/simulator/v1/cic/credit-reports";

    private final SimulatorRestWireClient wireClient;

    public SimulatorCreditAssessmentAdapter(SimulatorRestWireClient wireClient) {
        this.wireClient = wireClient;
    }

    @Override
    public CreditAssessment load(UnderwritingProviderContext context) {
        String operationReference = StableProviderOperationReference.forStep(
                context.underwritingExecutionId(),
                "CIC");
        CicWireRequest request = new CicWireRequest(
                operationReference,
                context.loanApplicationId().toString(),
                context.customerReference());

        try {
            CicWireResponse response = wireClient.post(
                    PATH,
                    ServiceTokenOperation.CIC,
                    context.correlationId(),
                    request,
                    CicWireResponse.class);
            boolean acceptable = ("CIC-" + operationReference).equals(response.creditReportId())
                    && "AVAILABLE".equals(response.reportStatus())
                    && "ELIGIBLE".equals(response.creditAssessment());
            return acceptable
                    ? CreditAssessment.ACCEPTABLE
                    : CreditAssessment.UNCERTAIN;
        } catch (SimulatorProviderUncertaintyException exception) {
            return CreditAssessment.UNCERTAIN;
        }
    }

    private record CicWireRequest(
            String inquiryRequestId,
            String applicationReference,
            String customerReference) {
    }

    private record CicWireResponse(
            String creditReportId,
            String reportStatus,
            String creditAssessment) {
    }
}
