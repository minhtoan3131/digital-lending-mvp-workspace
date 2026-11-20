package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fee.v1.CollectFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.FeePostingServiceGrpc;
import com.digitalbank.lending.simulator.fee.v1.Money;
import com.digitalbank.lending.simulator.platform.grpc.SimulatorGrpcServer;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcSecurityHeaders;
import io.grpc.Channel;
import io.grpc.ClientInterceptors;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Starts a gRPC client channel to the running Simulator and gives helpers for fee tests.
 */
abstract class AbstractFeeGrpcIT extends AbstractSimulatorSpringBootIT {

    static final String FEE_TOKEN = "saga-fee-token";
    static final String CORRELATION_ID = "44444444-4444-4444-8444-444444444444";
    static final String FEE_OPERATION_ID = "11111111-1111-4111-8111-111111111111";
    static final String APPLICATION_REFERENCE = "22222222-2222-4222-8222-222222222222";

    @Autowired
    private SimulatorGrpcServer grpcServer;

    private ManagedChannel channel;

    @BeforeEach
    void openChannel() {
        channel = ManagedChannelBuilder
                .forAddress("127.0.0.1", grpcServer.boundPort())
                .usePlaintext()
                .build();
    }

    @AfterEach
    void closeChannel() throws InterruptedException {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
    }

    /** A stub with a valid token, correlation ID and fee operation ID. */
    FeePostingServiceGrpc.FeePostingServiceBlockingStub feeStub() {
        return feeStub(FEE_TOKEN, CORRELATION_ID, FEE_OPERATION_ID);
    }

    /** A null value means that the header is not sent. */
    FeePostingServiceGrpc.FeePostingServiceBlockingStub feeStub(
            String token,
            String correlationId,
            String feeOperationId) {
        return FeePostingServiceGrpc
                .newBlockingStub(channelWith(metadata(token, correlationId, feeOperationId)))
                .withDeadlineAfter(2, TimeUnit.SECONDS);
    }

    Channel channelWith(Metadata metadata) {
        return ClientInterceptors.intercept(
                channel, MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    static Metadata metadata(String token, String correlationId, String feeOperationId) {
        Metadata metadata = new Metadata();
        if (token != null) {
            metadata.put(SimulatorGrpcSecurityHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (correlationId != null) {
            metadata.put(SimulatorGrpcSecurityHeaders.X_CORRELATION_ID, correlationId);
        }
        if (feeOperationId != null) {
            metadata.put(SimulatorGrpcSecurityHeaders.X_IDEMPOTENCY_KEY, feeOperationId);
        }
        return metadata;
    }

    static CollectFeeRequest validRequest() {
        return CollectFeeRequest.newBuilder()
                .setApplicationReference(APPLICATION_REFERENCE)
                .setDebitAccountRef("ACC-001")
                .setFeeAmount(Money.newBuilder().setAmount(100_000L).setCurrency("VND"))
                .build();
    }

    static void assertStatus(Runnable call, Status.Code expectedCode) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        exception -> assertThat(exception.getStatus().getCode())
                                .isEqualTo(expectedCode)
                );
    }

    int feeOperationCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_operation", Integer.class);
        return count == null ? 0 : count;
    }

    int journalCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_call_journal", Integer.class);
        return count == null ? 0 : count;
    }

    List<String> feeJournalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal WHERE call_name = 'FEE_COLLECT'",
                String.class
        );
    }
}
