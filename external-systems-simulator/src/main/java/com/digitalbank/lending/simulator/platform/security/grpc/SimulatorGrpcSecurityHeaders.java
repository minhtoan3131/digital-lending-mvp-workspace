package com.digitalbank.lending.simulator.platform.security.grpc;

import io.grpc.Metadata;

/**
 * Metadata keys accepted by Simulator gRPC provider boundaries.
 */
public final class SimulatorGrpcSecurityHeaders {

    public static final Metadata.Key<String> AUTHORIZATION = Metadata.Key.of(
            "authorization",
            Metadata.ASCII_STRING_MARSHALLER
    );
    public static final Metadata.Key<String> X_CORRELATION_ID = Metadata.Key.of(
            "x-correlation-id",
            Metadata.ASCII_STRING_MARSHALLER
    );
    public static final Metadata.Key<String> X_IDEMPOTENCY_KEY = Metadata.Key.of(
            "x-idempotency-key",
            Metadata.ASCII_STRING_MARSHALLER
    );

    private SimulatorGrpcSecurityHeaders() {
    }
}
