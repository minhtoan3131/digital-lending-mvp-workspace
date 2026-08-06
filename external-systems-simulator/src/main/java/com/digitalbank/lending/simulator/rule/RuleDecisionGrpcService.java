package com.digitalbank.lending.simulator.rule;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcRequestContext;
import com.digitalbank.lending.simulator.rule.v1.DecisionCode;
import com.digitalbank.lending.simulator.rule.v1.DecisionRuleServiceGrpc;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionRequest;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Implements deterministic Rule Engine decisions for the Simulator.
 *
 * <p>Generated Protobuf types remain at this provider boundary. The service
 * does not read Saga data or return a LoanApplication state.</p>
 */
@Service
public final class RuleDecisionGrpcService
        extends DecisionRuleServiceGrpc.DecisionRuleServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(RuleDecisionGrpcService.class);

    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorCallJournalWriter journalWriter;

    public RuleDecisionGrpcService(
            SimulatorFaultProfileService faultProfileService,
            SimulatorCallJournalWriter journalWriter) {
        this.faultProfileService = faultProfileService;
        this.journalWriter = journalWriter;
    }

    @Override
    public void evaluate(
            EvaluateDecisionRequest request,
            StreamObserver<EvaluateDecisionResponse> responseObserver) {
        try {
            RuleEvaluationRequestValidator.validate(request);
            UUID correlationId = SimulatorGrpcRequestContext.requireCorrelationId();
            boolean reject = faultProfileService.show().activeProfile()
                    == SimulatorFaultProfile.RULE_REJECT;

            EvaluateDecisionResponse response = reject
                    ? rejectedResponse(request)
                    : approvedResponse(request);

            record(request, correlationId, reject);
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (RuleProviderRequestException exception) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(exception.getMessage())
                    .asRuntimeException());
        } catch (RuntimeException exception) {
            log.error(
                    "Rule evaluation failed. exceptionType={}",
                    exception.getClass().getSimpleName()
            );
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Rule evaluation could not be completed")
                    .asRuntimeException());
        }
    }

    private static EvaluateDecisionResponse approvedResponse(EvaluateDecisionRequest request) {
        return EvaluateDecisionResponse.newBuilder()
                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                .setDecision(DecisionCode.DECISION_CODE_APPROVE)
                .setApprovedAmount(request.getRequestedAmount())
                .build();
    }

    private static EvaluateDecisionResponse rejectedResponse(EvaluateDecisionRequest request) {
        return EvaluateDecisionResponse.newBuilder()
                .setDecisionReference("RULE-" + request.getEvaluationRequestId())
                .setDecision(DecisionCode.DECISION_CODE_REJECT)
                .build();
    }

    private void record(
            EvaluateDecisionRequest request,
            UUID correlationId,
            boolean reject) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "RULE_EVALUATE",
                correlationId,
                request.getEvaluationRequestId(),
                reject ? "BUSINESS_REJECTED" : "SUCCESS",
                reject ? "RULE_REJECT" : "BASELINE_APPROVE"
        ));
    }
}

