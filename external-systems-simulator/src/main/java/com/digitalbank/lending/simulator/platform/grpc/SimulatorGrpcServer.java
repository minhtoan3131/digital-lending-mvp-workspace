package com.digitalbank.lending.simulator.platform.grpc;

import com.digitalbank.lending.simulator.platform.runtime.SimulatorUnderwritingProperties;
import com.digitalbank.lending.simulator.platform.security.SimulatorSecurityProperties;
import com.digitalbank.lending.simulator.platform.security.grpc.ScopedGrpcSecurityInterceptor;
import com.digitalbank.lending.simulator.platform.security.grpc.SimulatorGrpcServiceTokenVerifier;
import com.digitalbank.lending.simulator.rule.RuleDecisionGrpcService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Starts and stops the Simulator gRPC server with the Spring application.
 * Each gRPC service is registered with a security check for its own scope.
 */
@Component
public final class SimulatorGrpcServer implements SmartLifecycle {

    private static final String RULE_SCOPE = "simulator.rule.invoke";

    private final SimulatorUnderwritingProperties properties;
    private final RuleDecisionGrpcService ruleService;
    private final ScopedGrpcSecurityInterceptor ruleSecurityInterceptor;
    private volatile Server server;
    private volatile boolean running;

    public SimulatorGrpcServer(
            SimulatorUnderwritingProperties properties,
            RuleDecisionGrpcService ruleService,
            SimulatorGrpcServiceTokenVerifier tokenVerifier,
            SimulatorSecurityProperties securityProperties) {
        this.properties = properties;
        this.ruleService = ruleService;
        this.ruleSecurityInterceptor =
                new ScopedGrpcSecurityInterceptor(tokenVerifier, securityProperties, RULE_SCOPE);
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }

        try {
            server = ServerBuilder.forPort(properties.grpcPort())
                    .addService(ServerInterceptors.intercept(ruleService, ruleSecurityInterceptor))
                    .build()
                    .start();
            running = true;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not start Simulator gRPC server", exception);
        }
    }

    @Override
    public synchronized void stop() {
        if (server == null) {
            running = false;
            return;
        }

        server.shutdown();
        try {
            if (!server.awaitTermination(5, TimeUnit.SECONDS)) {
                server.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            server.shutdownNow();
        } finally {
            running = false;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    public int boundPort() {
        Server current = server;
        if (!running || current == null) {
            throw new IllegalStateException("Simulator gRPC server is not running");
        }
        return current.getPort();
    }
}
