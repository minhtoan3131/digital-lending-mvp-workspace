package com.digitalbank.lending.bff.document.adapter.out.dms;

import com.digitalbank.lending.bff.document.application.DocumentStoragePort;
import com.digitalbank.lending.bff.document.application.DocumentStorageTimeoutException;
import com.digitalbank.lending.bff.document.application.DocumentStorageUnavailableException;
import com.digitalbank.lending.bff.document.application.DocumentUploadConstraints;
import com.digitalbank.lending.bff.document.application.StoredDocument;
import com.digitalbank.lending.bff.document.application.UploadDocumentCommand;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.AbstractResource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Stores documents through the Simulator DMS Provider API. It sends the upload as a multipart
 * request with a service token and the correlation ID. The content is sent as a stream.
 *
 * <p>A response is accepted only when the status is {@code 201 Created}, the storage status is
 * {@code STORED}, and the reference, checksum, size and stored time are valid. Provider errors and
 * invalid
 * responses become safe storage failures. A transport timeout or I/O failure stays separate from
 * other
 * unavailable failures. Service token failures pass through unchanged.</p>
 *
 * <p>It does not retry. The provider may have stored the document even if the BFF got no response.
 * It
 * never logs tokens, file bytes or raw provider responses.</p>
 */
@Component
public final class DmsDocumentStorageAdapter implements DocumentStoragePort {

    private static final Logger log =
            LoggerFactory.getLogger(
                    DmsDocumentStorageAdapter.class
            );

    private static final String DMS_OBJECTS_PATH =
            "/simulator/v1/dms/objects";
    private static final String CORRELATION_HEADER =
            "X-Correlation-ID";
    private static final String STORED_STATUS = "STORED";
    private static final Pattern SHA256_PATTERN =
            Pattern.compile("[0-9a-f]{64}");

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    public DmsDocumentStorageAdapter(
            @Qualifier("documentDmsRestClient")
            RestClient restClient,
            ServiceTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    /**
     * The service token is requested before the stream is opened. The stream is read while the
     * request is
     * sent, never as a whole-file byte array.
     *
     * @throws DocumentStorageTimeoutException when a timeout or I/O failure gives no usable
     *     response
     * @throws DocumentStorageUnavailableException when DMS returns an error or an invalid response
     */
    @Override
    public StoredDocument store(UploadDocumentCommand command) {
        try {
            ServiceToken token = tokenProvider.getToken(
                    ServiceTokenTarget.SIMULATOR
            );

            ResponseEntity<DmsUploadWireResponse> response =
                    restClient.post()
                            .uri(DMS_OBJECTS_PATH)
                            .header(
                                    HttpHeaders.AUTHORIZATION,
                                    token.authorizationHeaderValue()
                            )
                            .header(
                                    CORRELATION_HEADER,
                                    command.correlationId()
                            )
                            .contentType(
                                    MediaType.MULTIPART_FORM_DATA
                            )
                            .body(multipartBody(command))
                            .retrieve()
                            .toEntity(
                                    DmsUploadWireResponse.class
                            );

            return mapUsableResponse(response, command);
        } catch (ResourceAccessException exception) {
            throw timeout(
                    FailureCategory.TIMEOUT_OR_IO,
                    command.correlationId()
            );
        } catch (RestClientResponseException exception) {
            throw unavailable(
                    FailureCategory.PROVIDER_HTTP_ERROR,
                    command.correlationId()
            );
        } catch (RestClientException exception) {
            if (isTimeoutOrIoFailure(exception)) {
                throw timeout(
                        FailureCategory.TIMEOUT_OR_IO,
                        command.correlationId()
                );
            }

            throw unavailable(
                    FailureCategory.INVALID_RESPONSE,
                    command.correlationId()
            );
        }
        // Do not catch Exception or RuntimeException here.
        // ServiceTokenUnavailableException must propagate unchanged.
    }

    private static boolean isTimeoutOrIoFailure(RestClientException exception) {
        Throwable current = exception;
        boolean containsIoFailure = false;

        while (current != null) {

            if (current instanceof JsonProcessingException) {
                return false;
            }

            if (current instanceof IOException) {
                containsIoFailure = true;
            }

            current = current.getCause();
        }

        return containsIoFailure;
    }

    private static MultiValueMap<String, Object> multipartBody(
            UploadDocumentCommand command
    ) {
        LinkedMultiValueMap<String, Object> body =
                new LinkedMultiValueMap<>();

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(
                MediaType.parseMediaType(command.contentType())
        );
        fileHeaders.setContentDispositionFormData(
                "file",
                command.originalFileName()
        );

        HttpEntity<DocumentContentResource> filePart =
                new HttpEntity<>(
                        new DocumentContentResource(command),
                        fileHeaders
                );

        body.add("file", filePart);
        body.add(
                "documentType",
                command.documentType().name()
        );
        body.add(
                "ownerCustomerNo",
                command.ownerCustomerNo()
        );

        return body;
    }

    private static StoredDocument mapUsableResponse(
            ResponseEntity<DmsUploadWireResponse> response,
            UploadDocumentCommand command
    ) {
        DmsUploadWireResponse body = response.getBody();

        if (response.getStatusCode() != HttpStatus.CREATED
                || body == null
                || !STORED_STATUS.equals(body.storageStatus())
                || body.documentReference() == null
                || body.documentReference().isBlank()
                || body.documentReference().length() > 64
                || body.checksumSha256() == null
                || !SHA256_PATTERN
                .matcher(body.checksumSha256())
                .matches()
                || body.sizeBytes() <= 0
                || body.sizeBytes()
                > DocumentUploadConstraints.MAX_FILE_SIZE_BYTES
                || body.sizeBytes() != command.sizeBytes()
                || body.storedAt() == null) {
            throw unavailable(
                    FailureCategory.INVALID_RESPONSE,
                    command.correlationId()
            );
        }

        return new StoredDocument(
                body.documentReference(),
                body.checksumSha256(),
                body.sizeBytes(),
                body.storedAt()
        );
    }

    private static DocumentStorageUnavailableException unavailable(
            FailureCategory category,
            String correlationId
    ) {
        log.warn(
                "DMS document storage is unavailable. "
                        + "category={} correlationId={}",
                category,
                correlationId
        );
        return new DocumentStorageUnavailableException();
    }

    private static DocumentStorageTimeoutException timeout(
            FailureCategory category,
            String correlationId
    ) {
        log.warn(
                "DMS document storage timed out. "
                        + "category={} correlationId={}",
                category,
                correlationId
        );
        return new DocumentStorageTimeoutException();
    }

    /**
     * A Spring {@code Resource} over the upload stream. It never holds the whole document in
     * memory.
     */
    private static final class DocumentContentResource
            extends AbstractResource {

        private final UploadDocumentCommand command;

        private DocumentContentResource(
                UploadDocumentCommand command
        ) {
            this.command = command;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return command.contentSource().openStream();
        }

        @Override
        public String getFilename() {
            return command.originalFileName();
        }

        @Override
        public long contentLength() {
            return command.sizeBytes();
        }

        @Override
        public String getDescription() {
            return "DMS document upload content";
        }
    }

    private record DmsUploadWireResponse(
            String documentReference,
            String storageStatus,
            String checksumSha256,
            long sizeBytes,
            Instant storedAt
    ) {
    }

    private enum FailureCategory {
        TIMEOUT_OR_IO,
        PROVIDER_HTTP_ERROR,
        INVALID_RESPONSE
    }
}
