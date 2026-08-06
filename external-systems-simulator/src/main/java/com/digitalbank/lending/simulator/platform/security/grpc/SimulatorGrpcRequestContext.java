package com.digitalbank.lending.simulator.platform.security.grpc;

import io.grpc.Context;
import java.util.UUID;

/**
 * Carries validated technical request data from the interceptor to the service.
 */
public final class SimulatorGrpcRequestContext {

    static final Context.Key<UUID> CORRELATION_ID =
            Context.key("simulator-grpc-correlation-id");

    private SimulatorGrpcRequestContext() {
    }

    public static UUID requireCorrelationId() {
        UUID correlationId = CORRELATION_ID.get();
        if (correlationId == null) {
            throw new IllegalStateException("Validated gRPC correlation ID is missing");
        }
        return correlationId;
    }
}

