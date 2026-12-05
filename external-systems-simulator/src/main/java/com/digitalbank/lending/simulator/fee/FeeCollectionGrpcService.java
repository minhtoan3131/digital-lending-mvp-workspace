package com.digitalbank.lending.simulator.fee;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fee.v1.CollectFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.CollectFeeResponse;
import com.digitalbank.lending.simulator.fee.v1.FeeCollectionOutcome;
import com.digitalbank.lending.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeResponse;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeOperationOutcomeWriter;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeOperationStore;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcRequestContext;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Exposes both fee operations under one gRPC scope. The refund delegate keeps the
 * refund rules separate from fee collection.
 *
 * <p>A repeated call gets the stored result. The active fault profile never changes a stored
 * result. {@code FEE_UNAVAILABLE} blocks every call and stores nothing.</p>
 */
@Service
public final class FeeCollectionGrpcService
        extends FeePostingServiceGrpc.FeePostingServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(FeeCollectionGrpcService.class);
    private static final String CALL_NAME = "FEE_COLLECT";

    private final SimulatorFaultProfileService faultProfileService;
    private final FeeOperationStore store;
    private final FeeOperationOutcomeWriter outcomeWriter;
    private final SimulatorCallJournalWriter journalWriter;
    private final Clock clock;
    private final FeeRefundGrpcOperation refundOperation;

    public FeeCollectionGrpcService(
            SimulatorFaultProfileService faultProfileService,
            FeeOperationStore store,
            FeeOperationOutcomeWriter outcomeWriter,
            SimulatorCallJournalWriter journalWriter,
            Clock clock,
            FeeRefundGrpcOperation refundOperation) {
        this.faultProfileService = faultProfileService;
        this.store = store;
        this.outcomeWriter = outcomeWriter;
        this.journalWriter = journalWriter;
        this.clock = clock;
        this.refundOperation = refundOperation;
    }

    @Override
    public void collectFee(
            CollectFeeRequest request,
            StreamObserver<CollectFeeResponse> responseObserver) {
        try {
            FeeCollectionCommand command = FeeCollectionRequestValidator.validate(
                    request, SimulatorGrpcRequestContext.idempotencyKey().orElse(null));
            UUID correlationId = SimulatorGrpcRequestContext.requireCorrelationId();
            SimulatorFaultProfile profile = faultProfileService.show().activeProfile();

            if (profile == SimulatorFaultProfile.FEE_UNAVAILABLE) {
                journal(command, correlationId, "UNAVAILABLE", "Fee service is unavailable");
                responseObserver.onError(Status.UNAVAILABLE
                        .withDescription("Fee service is unavailable")
                        .asRuntimeException());
                return;
            }

            FeeOperationOutcome outcome = findOrCollect(command, correlationId, profile);
            responseObserver.onNext(toResponse(outcome));
            responseObserver.onCompleted();
        } catch (FeeProviderRequestException exception) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription(exception.getMessage())
                    .asRuntimeException());
        } catch (RuntimeException exception) {
            log.error(
                    "Fee collection failed. exceptionType={}",
                    exception.getClass().getSimpleName()
            );
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Fee collection could not be completed")
                    .asRuntimeException());
        }
    }

    @Override
    public void refundFee(
            RefundFeeRequest request, StreamObserver<RefundFeeResponse> responseObserver) {
        refundOperation.refund(request, responseObserver);
    }

    /**
     * Looks up the stored result first. Only a new fee operation is decided and saved.
     */
    private FeeOperationOutcome findOrCollect(
            FeeCollectionCommand command,
            UUID correlationId,
            SimulatorFaultProfile profile) {
        Optional<FeeOperationOutcome> stored = store.findByFeeOperationId(command.feeOperationId());
        if (stored.isPresent()) {
            journal(command, correlationId, "REPLAYED", "Stored fee result was returned");
            return stored.get();
        }

        // The writer saves the result and the journal entry in one transaction. If another call
        // saved first, it returns that stored result and writes the REPLAYED entry itself.
        return outcomeWriter.record(decide(command, profile), correlationId);
    }

    private FeeOperationOutcome decide(FeeCollectionCommand command, SimulatorFaultProfile profile) {
        boolean declined = profile == SimulatorFaultProfile.FEE_DECLINED;
        return new FeeOperationOutcome(
                command.feeOperationId(),
                command.applicationReference(),
                declined ? FeeOperationOutcome.Outcome.DECLINED : FeeOperationOutcome.Outcome.COLLECTED,
                declined ? null : UUID.randomUUID().toString(),
                command.feeAmount(),
                command.currency(),
                Instant.now(clock)
        );
    }

    private static CollectFeeResponse toResponse(FeeOperationOutcome outcome) {
        CollectFeeResponse.Builder response = CollectFeeResponse.newBuilder();
        switch (outcome.outcome()) {
            case COLLECTED -> response
                    .setOutcome(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED)
                    .setTransactionReference(outcome.transactionReference());
            case DECLINED -> response
                    .setOutcome(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_DECLINED);
        }
        return response.build();
    }

    private void journal(
            FeeCollectionCommand command,
            UUID correlationId,
            String resultStatus,
            String detail) {
        journalWriter.record(new SimulatorCallJournalWriteCommand(
                CALL_NAME,
                correlationId,
                command.feeOperationId().toString(),
                resultStatus,
                detail
        ));
    }
}
