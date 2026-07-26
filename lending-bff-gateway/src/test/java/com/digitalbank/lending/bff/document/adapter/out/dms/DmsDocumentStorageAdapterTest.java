package com.digitalbank.lending.bff.document.adapter.out.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.document.application.DocumentContentSource;
import com.digitalbank.lending.bff.document.application.DocumentStorageTimeoutException;
import com.digitalbank.lending.bff.document.application.DocumentStorageUnavailableException;
import com.digitalbank.lending.bff.document.application.DocumentType;
import com.digitalbank.lending.bff.document.application.StoredDocument;
import com.digitalbank.lending.bff.document.application.UploadDocumentCommand;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Tests the HTTP contract of {@link DmsDocumentStorageAdapter}.
 *
 * <p>The tests use {@link MockWebServer} as a fake DMS server.
 * They verify the request sent by the adapter and the result returned
 * to the application.</p>
 */
class DmsDocumentStorageAdapterTest {

    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";

    private static final String CHECKSUM =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                    + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    private static final Instant STORED_AT =
            Instant.parse("2026-07-25T00:00:01Z");

    private MockWebServer server;
    private RestClient restClient;
    private ServiceTokenTarget requestedTokenTarget;

    private final ServiceTokenProvider tokenProvider = target -> {
        requestedTokenTarget = target;

        return new ServiceToken(
                "service-token-value",
                "Bearer",
                Instant.now().plusSeconds(300)
        );
    };

    @BeforeEach
    void startServer() throws IOException {
        server = new MockWebServer();
        server.start();

        restClient = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .build();
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    /**
     * Verifies a successful upload.
     *
     * <p>The adapter must send the correct path, headers and multipart fields.
     * It must also map the provider response to {@link StoredDocument}.</p>
     */
    @Test
    void store_ShouldSendExactMultipartAndMapResult_WhenProviderStoresDocument()
            throws Exception {
        TrackingContentSource contentSource =
                new TrackingContentSource(
                        new byte[]{1, 2, 3}
                );

        server.enqueue(createdResponse(validResponseJson()));

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                tokenProvider
        );

        StoredDocument result = adapter.store(
                command(contentSource)
        );

        assertThat(result.documentId())
                .isEqualTo("DMS-OBJ-001");
        assertThat(result.checksumSha256())
                .isEqualTo(CHECKSUM);
        assertThat(result.sizeBytes())
                .isEqualTo(3L);
        assertThat(result.storedAt())
                .isEqualTo(STORED_AT);

        RecordedRequest request = server.takeRequest(
                1,
                TimeUnit.SECONDS
        );

        assertThat(request).isNotNull();
        assertThat(request.getMethod())
                .isEqualTo("POST");
        assertThat(request.getPath())
                .isEqualTo("/simulator/v1/dms/objects");
        assertThat(request.getHeader("Authorization"))
                .isEqualTo("Bearer service-token-value");
        assertThat(request.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID);
        assertThat(request.getHeader("Content-Type"))
                .startsWith("multipart/form-data;boundary=");

        String multipartBody = request.getBody().readUtf8();

        assertThat(multipartBody)
                .contains(
                        "name=\"file\"",
                        "filename=\"income-proof.pdf\"",
                        "Content-Type: application/pdf",
                        "name=\"documentType\"",
                        "INCOME_PROOF",
                        "name=\"ownerCustomerNo\"",
                        "CIF000001"
                )
                .doesNotContain(
                        "customer-token",
                        "storageKey"
                );

        assertThat(requestedTokenTarget)
                .isEqualTo(ServiceTokenTarget.SIMULATOR);
        assertThat(contentSource.openCount())
                .isEqualTo(1);
        assertThat(contentSource.readByteCount())
                .isEqualTo(3);
        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that the adapter rejects a response when important provider
     * data is missing or invalid.
     *
     * @param scenario     description shown in the test result
     * @param responseBody provider response used by the test
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidProviderResponses")
    void store_ShouldSignalUnavailable_WhenProviderResponseIsUnusable(
            String scenario,
            String responseBody
    ) {
        server.enqueue(createdResponse(responseBody));

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                tokenProvider
        );

        assertThatThrownBy(() -> adapter.store(command(
                new TrackingContentSource(new byte[]{1, 2, 3})
        )))
                .isInstanceOf(
                        DocumentStorageUnavailableException.class
                )
                .hasMessage("Document storage is unavailable");

        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that the adapter accepts only HTTP 201 Created as success.
     */
    @Test
    void store_ShouldSignalUnavailable_WhenProviderStatusIsNotCreated() {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader(
                        "Content-Type",
                        MediaType.APPLICATION_JSON_VALUE
                )
                .setBody(validResponseJson()));

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                tokenProvider
        );

        assertThatThrownBy(() -> adapter.store(command(
                new TrackingContentSource(new byte[]{1, 2, 3})
        )))
                .isInstanceOf(
                        DocumentStorageUnavailableException.class
                );

        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that malformed JSON becomes a safe unavailable error.
     *
     * <p>The raw provider response must not appear in the exception
     * message.</p>
     */
    @Test
    void store_ShouldSignalUnavailable_WhenProviderJsonIsMalformed() {
        server.enqueue(createdResponse("{not-json"));

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                tokenProvider
        );

        assertThatThrownBy(() -> adapter.store(command(
                new TrackingContentSource(new byte[]{1, 2, 3})
        )))
                .isInstanceOf(
                        DocumentStorageUnavailableException.class
                )
                .hasMessageNotContaining("{not-json");

        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that the adapter does not retry when the provider returns
     * a server error.
     */
    @Test
    void store_ShouldSignalUnavailableWithoutRetry_WhenProviderReturnsServerError() {
        server.enqueue(new MockResponse()
                .setResponseCode(503)
                .setBody("raw provider body must not escape"));

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                tokenProvider
        );

        assertThatThrownBy(() -> adapter.store(command(
                new TrackingContentSource(new byte[]{1, 2, 3})
        )))
                .isInstanceOf(
                        DocumentStorageUnavailableException.class
                )
                .hasMessage("Document storage is unavailable")
                .hasMessageNotContaining("raw provider body");

        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that a slow provider causes a storage timeout error.
     */
    @Test
    void store_ShouldSignalTimeout_WhenProviderDoesNotRespondInTime() {
        server.enqueue(createdResponse(validResponseJson())
                .setBodyDelay(1, TimeUnit.SECONDS));

        DmsDocumentStorageAdapter adapter = adapter(
                shortTimeoutRestClient(),
                tokenProvider
        );

        assertThatThrownBy(() -> adapter.store(command(
                new TrackingContentSource(new byte[]{1, 2, 3})
        )))
                .isInstanceOf(
                        DocumentStorageTimeoutException.class
                )
                .hasMessage("Document storage timed out");

        assertThat(server.getRequestCount())
                .isEqualTo(1);
    }

    /**
     * Verifies that a service-token error is propagated unchanged.
     *
     * <p>The adapter must not open the document stream or send an HTTP
     * request when the token is unavailable.</p>
     */
    @Test
    void store_ShouldPropagateTokenFailure_WhenServiceTokenIsUnavailable() {
        ServiceTokenUnavailableException tokenFailure =
                new ServiceTokenUnavailableException(
                        ServiceTokenTarget.SIMULATOR,
                        "Simulator service token is unavailable"
                );

        ServiceTokenProvider failingTokenProvider = target -> {
            throw tokenFailure;
        };

        TrackingContentSource contentSource =
                new TrackingContentSource(
                        new byte[]{1, 2, 3}
                );

        DmsDocumentStorageAdapter adapter = adapter(
                restClient,
                failingTokenProvider
        );

        assertThatThrownBy(() -> adapter.store(
                command(contentSource)
        )).isSameAs(tokenFailure);

        assertThat(server.getRequestCount())
                .isZero();
        assertThat(contentSource.openCount())
                .isZero();
    }

    private DmsDocumentStorageAdapter adapter(
            RestClient client,
            ServiceTokenProvider serviceTokenProvider
    ) {
        return new DmsDocumentStorageAdapter(
                client,
                serviceTokenProvider
        );
    }

    /**
     * Creates a valid upload command used by the tests.
     */
    private UploadDocumentCommand command(
            DocumentContentSource contentSource
    ) {
        return new UploadDocumentCommand(
                "CIF000001",
                DocumentType.INCOME_PROOF,
                "income-proof.pdf",
                "application/pdf",
                3L,
                contentSource,
                CORRELATION_ID,
                Instant.parse("2026-07-25T00:00:00Z")
        );
    }

    /**
     * Creates a client with a short timeout for the timeout test.
     */
    private RestClient shortTimeoutRestClient() {
        Duration timeout = Duration.ofMillis(100);

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        requestFactory.setReadTimeout(timeout);

        return RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(requestFactory)
                .build();
    }

    private static MockResponse createdResponse(String body) {
        return new MockResponse()
                .setResponseCode(201)
                .setHeader(
                        "Content-Type",
                        MediaType.APPLICATION_JSON_VALUE
                )
                .setBody(body);
    }

    private static String validResponseJson() {
        return responseJson(
                "DMS-OBJ-001",
                "STORED",
                CHECKSUM,
                3L,
                "\"2026-07-25T00:00:01Z\""
        );
    }

    /**
     * Provides provider responses that are valid JSON but fail the adapter's
     * response validation rules.
     */
    private static Stream<Arguments> invalidProviderResponses() {
        return Stream.of(
                Arguments.of(
                        "storage status is not STORED",
                        responseJson(
                                "DMS-OBJ-001",
                                "PENDING",
                                CHECKSUM,
                                3L,
                                "\"2026-07-25T00:00:01Z\""
                        )
                ),
                Arguments.of(
                        "document reference is blank",
                        responseJson(
                                " ",
                                "STORED",
                                CHECKSUM,
                                3L,
                                "\"2026-07-25T00:00:01Z\""
                        )
                ),
                Arguments.of(
                        "checksum is not lowercase SHA-256",
                        responseJson(
                                "DMS-OBJ-001",
                                "STORED",
                                "A".repeat(64),
                                3L,
                                "\"2026-07-25T00:00:01Z\""
                        )
                ),
                Arguments.of(
                        "provider size does not match request",
                        responseJson(
                                "DMS-OBJ-001",
                                "STORED",
                                CHECKSUM,
                                2L,
                                "\"2026-07-25T00:00:01Z\""
                        )
                ),
                Arguments.of(
                        "stored time is missing",
                        responseJson(
                                "DMS-OBJ-001",
                                "STORED",
                                CHECKSUM,
                                3L,
                                "null"
                        )
                )
        );
    }

    private static String responseJson(
            String reference,
            String status,
            String checksum,
            long size,
            String storedAtJson
    ) {
        return """
                {
                  "documentReference": "%s",
                  "storageStatus": "%s",
                  "checksumSha256": "%s",
                  "sizeBytes": %d,
                  "storedAt": %s
                }
                """.formatted(
                reference,
                status,
                checksum,
                size,
                storedAtJson
        );
    }

    /**
     * A test content source that counts how often the stream is opened and
     * how many bytes are read.
     *
     * <p>This helps verify that the adapter streams the file instead of
     * loading the whole file before sending it.</p>
     */
    private static final class TrackingContentSource
            implements DocumentContentSource {

        private final byte[] content;
        private int openCount;
        private int readByteCount;

        private TrackingContentSource(byte[] content) {
            this.content = content.clone();
        }

        @Override
        public InputStream openStream() {
            openCount++;

            return new FilterInputStream(
                    new ByteArrayInputStream(content)
            ) {
                // Count a byte when the caller reads one byte at a time.
                @Override
                public int read() throws IOException {
                    int value = super.read();

                    if (value != -1) {
                        readByteCount++;
                    }

                    return value;
                }

                // Count all bytes when the caller reads into a buffer.
                @Override
                public int read(
                        byte[] buffer,
                        int offset,
                        int length
                ) throws IOException {
                    int read = super.read(
                            buffer,
                            offset,
                            length
                    );

                    if (read > 0) {
                        readByteCount += read;
                    }

                    return read;
                }
            };
        }

        private int openCount() {
            return openCount;
        }

        private int readByteCount() {
            return readByteCount;
        }
    }
}

