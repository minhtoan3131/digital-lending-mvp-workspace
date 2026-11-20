package com.digitalbank.lending.simulator.platform.security.grpc;

import io.grpc.Context;
import java.util.Optional;
import java.util.UUID;

/**
 * Carries technical request data from the interceptor to the service.
 */
public final class SimulatorGrpcRequestContext {

    static final Context.Key<UUID> CORRELATION_ID =
            Context.key("simulator-grpc-correlation-id");
    static final Context.Key<String> IDEMPOTENCY_KEY =
            Context.key("simulator-grpc-idempotency-key");

    private SimulatorGrpcRequestContext() {
    }

    public static UUID requireCorrelationId() {
        UUID correlationId = CORRELATION_ID.get();
        if (correlationId == null) {
            throw new IllegalStateException("Validated gRPC correlation ID is missing");
        }
        return correlationId;
    }

    /**
     * Returns the idempotency key text exactly as the client sent it. It is not validated here.
     * The service that needs the key must validate it.
     */
    public static Optional<String> idempotencyKey() {
        return Optional.ofNullable(IDEMPOTENCY_KEY.get());
    }
}
