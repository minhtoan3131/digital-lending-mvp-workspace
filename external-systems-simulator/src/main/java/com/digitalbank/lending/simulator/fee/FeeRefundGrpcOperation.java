package com.digitalbank.lending.simulator.fee;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fee.v1.FeeRefundOutcome;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeResponse;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeRefundOutcomeWriter;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeRefundOutcomeWriter.Refunded;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeRefundOutcomeWriter.Rejected;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcRequestContext;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Validates refund requests and returns only committed refund results.
 * The fee service unavailable profile blocks both new refunds and replays.
 */
@Component
final class FeeRefundGrpcOperation {

    private static final Logger log = LoggerFactory.getLogger(FeeRefundGrpcOperation.class);
    private static final Status INVALID_REQUEST =
            Status.INVALID_ARGUMENT.withDescription("The fee refund request is invalid");

    private final SimulatorFaultProfileService faultProfileService;
    private final FeeRefundOutcomeWriter outcomeWriter;
    private final SimulatorCallJournalWriter journalWriter;

    FeeRefundGrpcOperation(
            SimulatorFaultProfileService faultProfileService,
            FeeRefundOutcomeWriter outcomeWriter,
            SimulatorCallJournalWriter journalWriter) {
        this.faultProfileService = faultProfileService;
        this.outcomeWriter = outcomeWriter;
        this.journalWriter = journalWriter;
    }

    void refund(RefundFeeRequest request, StreamObserver<RefundFeeResponse> observer) {
        try {
            FeeRefundCommand command = validate(request);
            UUID correlationId = SimulatorGrpcRequestContext.requireCorrelationId();
            SimulatorFaultProfile profile = faultProfileService.show().activeProfile();
            if (profile == SimulatorFaultProfile.FEE_UNAVAILABLE) {
                journalWriter.record(new SimulatorCallJournalWriteCommand(
                        FeeRefundOutcomeWriter.CALL_NAME, correlationId,
                        command.refundOperationId().toString(), "UNAVAILABLE",
                        "Fee service is unavailable"));
                observer.onError(Status.UNAVAILABLE.withDescription("Fee service is unavailable")
                        .asRuntimeException());
                return;
            }

            switch (outcomeWriter.record(command, correlationId)) {
                case Refunded refunded -> {
                    observer.onNext(RefundFeeResponse.newBuilder()
                            .setOutcome(FeeRefundOutcome.FEE_REFUND_OUTCOME_REFUNDED)
                            .setRefundReference(refunded.reference())
                            .build());
                    observer.onCompleted();
                }
                case Rejected rejected -> observer.onError(rejectionStatus(rejected));
            }
        } catch (StatusRuntimeException exception) {
            observer.onError(exception);
        } catch (RuntimeException exception) {
            log.error("Fee refund failed. exceptionType={}", exception.getClass().getSimpleName());
            observer.onError(Status.INTERNAL.withDescription("Fee refund could not be completed")
                    .asRuntimeException());
        }
    }

    private static FeeRefundCommand validate(RefundFeeRequest request) {
        UUID refundId = parseUuid(SimulatorGrpcRequestContext.idempotencyKey().orElse(""));
        UUID feeId = parseUuid(request.getFeeOperationId());
        UUID applicationReference = parseUuid(request.getApplicationReference());
        var amount = request.getRefundAmount();
        if (refundId.version() != 4 || refundId.variant() != 2
                || feeId.version() != 4 || feeId.variant() != 2
                || !request.getUnknownFields().asMap().isEmpty()
                || !request.hasRefundAmount() || !amount.getUnknownFields().asMap().isEmpty()
                || amount.getAmount() <= 0
                || !FeeOperationOutcome.CURRENCY.equals(amount.getCurrency())) {
            throw INVALID_REQUEST.asRuntimeException();
        }

        return new FeeRefundCommand(refundId, feeId, applicationReference, amount.getAmount());
    }

    private static UUID parseUuid(String value) {
        UUID id;
        try {
            id = UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw INVALID_REQUEST.asRuntimeException();
        }
        if (!id.toString().equals(value)) {
            throw INVALID_REQUEST.asRuntimeException();
        }
        return id;
    }

    private static StatusRuntimeException rejectionStatus(Rejected rejected) {
        return switch (rejected) {
            case NOT_COLLECTED -> Status.FAILED_PRECONDITION
                    .withDescription("The original fee was not collected").asRuntimeException();
            case REQUEST_MISMATCH -> Status.INVALID_ARGUMENT
                    .withDescription("The refund must match the collected fee").asRuntimeException();
            case ALREADY_REFUNDED -> Status.FAILED_PRECONDITION
                    .withDescription("The original fee was already refunded")
                    .asRuntimeException();
        };
    }
}
