package com.digitalbank.lending.bff.platform.security.m2m;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates a fake token server for M2M token tests.
 *
 * <p>This class is only used in tests. It starts a mock HTTP server
 * and creates a {@link RestClient} that can call this server.
 *
 * <p>The fake server can return a success response or a server error.
 * The tests use it to check how the token provider works.
 *
 * <p>The request count is used to check token cache behavior.
 * For example, if the token is still valid, the provider should not
 * call the token endpoint again.
 */
final class FakeTokenRestClientFactory {

    private final MockWebServer server;
    /**
     * Counts how many HTTP requests are sent to the fake token endpoint.
     *
     * <p>AtomicInteger is used because this counter is changed inside
     * a RestClient interceptor. The current tests are simple, but this
     * keeps the counter safe if a later test uses more than one thread.
     */
    private final AtomicInteger requestCount = new AtomicInteger();

    private FakeTokenRestClientFactory(MockWebServer server) {
        this.server = server;
    }

    /**
     * Creates a fake token server that returns HTTP 200.
     *
     * @param responseBody the JSON body returned by the fake token server
     * @return a factory with one success response
     */
    static FakeTokenRestClientFactory success(String responseBody) {
        MockWebServer server = new MockWebServer();
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(responseBody));

        return new FakeTokenRestClientFactory(server);
    }

    /**
     * Creates a fake token server that returns HTTP 500.
     *
     * @return a factory with one server error response
     */
    static FakeTokenRestClientFactory serverError() {
        MockWebServer server = new MockWebServer();
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"error\":\"server_error\"}"));

        return new FakeTokenRestClientFactory(server);
    }

    /**
     * Starts the fake server and creates a RestClient for it.
     *
     * <p>The RestClient counts each HTTP request. Tests can use this
     * count to check if the token provider calls the endpoint again.
     *
     * @return a RestClient that calls the fake token server
     */
    RestClient restClient() {
        try {
            server.start();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start mock token server", exception);
        }

        String baseUrl = server.url("/realms/digital-lending-mvp/protocol/openid-connect/token").toString();

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestInterceptor((request, body, execution) -> {
                    requestCount.incrementAndGet();
                    return execution.execute(request, body);
                })
                .build();
    }

    /**
     * Returns how many requests the RestClient sent.
     *
     * @return the number of requests sent to the fake token server
     */
    int requestCount() {
        return requestCount.get();
    }

    /**
     * Returns the fake token endpoint URL.
     *
     * @return the token endpoint URL of the fake server
     */
    String tokenEndpoint() {
        return server.url("/realms/digital-lending-mvp/protocol/openid-connect/token").toString();
    }
}