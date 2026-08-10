package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingProviderContext;
import com.digitalbank.lending.saga.underwriting.application.port.out.VerifyIdentityPort;
import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import org.springframework.stereotype.Component;

/**
 * Calls the Simulator eKYC endpoint and converts provider verification fields
 * into the canonical identity assessment used by the underwriting core.
 */
@Component
public final class SimulatorIdentityVerificationAdapter implements VerifyIdentityPort {

    private static final String PATH = "/simulator/v1/ekyc/verification-cases";

    private final SimulatorRestWireClient wireClient;

    public SimulatorIdentityVerificationAdapter(SimulatorRestWireClient wireClient) {
        this.wireClient = wireClient;
    }

    @Override
    public IdentityAssessment verify(UnderwritingProviderContext context) {
        String operationReference = StableProviderOperationReference.forStep(
                context.underwritingExecutionId(),
                "EKYC");
        EkycWireRequest request = new EkycWireRequest(
                operationReference,
                context.loanApplicationId().toString(),
                context.customerReference());

        try {
            EkycWireResponse response = wireClient.post(
                    PATH,
                    ServiceTokenOperation.EKYC,
                    context.correlationId(),
                    request,
                    EkycWireResponse.class);
            boolean verified = ("EKYC-" + operationReference)
                    .equals(response.verificationCaseId())
                    && "VERIFIED".equals(response.verificationStatus());
            return verified
                    ? IdentityAssessment.VERIFIED
                    : IdentityAssessment.UNCERTAIN;
        } catch (SimulatorProviderUncertaintyException exception) {
            return IdentityAssessment.UNCERTAIN;
        }
    }

    private record EkycWireRequest(
            String verificationRequestId,
            String applicationReference,
            String customerReference) {
    }

    private record EkycWireResponse(
            String verificationCaseId,
            String verificationStatus) {
    }
}
