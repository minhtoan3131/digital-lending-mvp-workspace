package com.digitalbank.lending.simulator.platform.security.grpc;

import com.digitalbank.lending.simulator.platform.security.SimulatorSecurityProperties;
import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentity;
import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Authenticates and authorizes calls to one Simulator gRPC service before the service logic runs.
 * Each service gets its own instance with the scope that service requires.
 */
public final class ScopedGrpcSecurityInterceptor implements ServerInterceptor {

    private static final Pattern UUID_V4 = Pattern.compile(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
    );

    private final SimulatorGrpcServiceTokenVerifier tokenVerifier;
    private final SimulatorSecurityProperties securityProperties;
    private final String requiredScope;

    public ScopedGrpcSecurityInterceptor(
            SimulatorGrpcServiceTokenVerifier tokenVerifier,
            SimulatorSecurityProperties securityProperties,
            String requiredScope) {
        if (requiredScope == null || requiredScope.isBlank()) {
            throw new IllegalArgumentException("Required scope must not be blank");
        }
        this.tokenVerifier = tokenVerifier;
        this.securityProperties = securityProperties;
        this.requiredScope = requiredScope;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {
        SimulatorServiceIdentity identity;
        try {
            identity = tokenVerifier.verifyAuthorizationHeader(
                    headers.get(SimulatorGrpcSecurityHeaders.AUTHORIZATION)
            );
        } catch (AuthenticationException | JwtException exception) {
            Status status = Status.UNAUTHENTICATED
                    .withDescription("Authentication is required");
            return reject(call, status);
        } catch (AccessDeniedException exception) {
            return reject(call, Status.PERMISSION_DENIED.withDescription("Access is denied"));
        }

        if (!securityProperties.trustedSagaClientId().equals(identity.authorizedParty())
                || !identity.scopes().contains(requiredScope)) {
            return reject(call, Status.PERMISSION_DENIED.withDescription("Access is denied"));
        }

        UUID correlationId = parseCorrelationId(
                headers.get(SimulatorGrpcSecurityHeaders.X_CORRELATION_ID)
        );
        if (correlationId == null) {
            Status status = Status.INVALID_ARGUMENT
                    .withDescription("Correlation ID is invalid");
            return reject(call, status);
        }

        Context context = Context.current()
                .withValue(SimulatorGrpcRequestContext.CORRELATION_ID, correlationId);
        String idempotencyKey = headers.get(SimulatorGrpcSecurityHeaders.X_IDEMPOTENCY_KEY);
        if (idempotencyKey != null) {
            context = context.withValue(SimulatorGrpcRequestContext.IDEMPOTENCY_KEY, idempotencyKey);
        }
        return Contexts.interceptCall(context, call, headers, next);
    }

    private static UUID parseCorrelationId(String value) {
        if (value == null || !UUID_V4.matcher(value).matches()) {
            return null;
        }
        return UUID.fromString(value);
    }

    private static <ReqT, RespT> ServerCall.Listener<ReqT> reject(
            ServerCall<ReqT, RespT> call,
            Status status) {
        call.close(status, new Metadata());
        return new ServerCall.Listener<>() {
        };
    }
}
