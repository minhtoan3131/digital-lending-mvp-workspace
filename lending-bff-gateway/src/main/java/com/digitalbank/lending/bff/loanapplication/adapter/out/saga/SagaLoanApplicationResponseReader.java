package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

/**
 * Validates the local read/sign wire contract before application mapping.
 *
 * <p>The mapper is copied so strict parsing does not change other features.
 * Missing fields, extra fields, duplicate keys, trailing JSON, scalar type
 * coercion, and mismatched correlation values are rejected.</p>
 *
 * <p>Raw messages, response bodies, and parser causes are never placed in
 * the safe failure exception. This reader does not log any response data.</p>
 */
@Component
final class SagaLoanApplicationResponseReader {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private final ObjectMapper mapper;

    SagaLoanApplicationResponseReader(ObjectMapper mapper) {
        this.mapper = mapper.copy()
                .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    JsonNode success(ResponseEntity<byte[]> response, Set<String> fields, String correlationId) {
        return success(response, 200, fields, correlationId);
    }

    JsonNode success(
            ResponseEntity<byte[]> response,
            int expectedStatus,
            Set<String> fields,
            String correlationId) {
        require(response.getStatusCode().value() == expectedStatus);
        JsonNode body = read(response.getHeaders(), response.getBody(), correlationId);
        exactFields(body, fields);
        return body;
    }

    /**
     * Returns a known error only when the complete error contract agrees.
     * The downstream human message is checked for type, then discarded.
     */
    Failure error(RestClientResponseException exception, String correlationId) {
        JsonNode body = read(exception.getResponseHeaders(),
                exception.getResponseBodyAsByteArray(), correlationId);
        exactFields(body, Set.of("error", "meta"));
        JsonNode error = body.get("error");
        JsonNode meta = body.get("meta");
        exactFields(error, Set.of("code", "message", "retryable", "details"));
        exactFields(meta, Set.of("correlationId", "timestamp"));
        require(correlationId.equals(text(meta, "correlationId")));
        instant(meta, "timestamp");
        text(error, "message");
        require(error.get("details").isArray() && error.get("details").isEmpty());

        Failure failure;
        try {
            failure = Failure.valueOf(text(error, "code"));
        } catch (IllegalArgumentException exceptionFromCode) {
            throw new InvalidResponseException();
        }
        require(exception.getStatusCode().value() == failure.status);
        require(bool(error, "retryable") == failure.retryable);
        return failure;
    }

    private JsonNode read(HttpHeaders headers, byte[] bytes, String correlationId) {
        require(headers != null && bytes != null && bytes.length > 0);
        List<String> values = headers.get(CORRELATION_HEADER);
        require(values != null && values.size() == 1 && correlationId.equals(values.getFirst()));
        try {
            MediaType contentType = headers.getContentType();
            require(contentType != null
                    && MediaType.APPLICATION_JSON.isCompatibleWith(contentType));
            JsonNode body = mapper.readTree(bytes);
            require(body != null && body.isObject());
            return body;
        } catch (IOException | IllegalArgumentException exception) {
            throw new InvalidResponseException();
        }
    }

    static void exactFields(JsonNode node, Set<String> fields) {
        require(node != null && node.isObject());
        Set<String> actual = new HashSet<>();
        node.fieldNames().forEachRemaining(actual::add);
        require(actual.equals(fields));
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        require(value != null && value.isTextual() && !value.textValue().isBlank());
        return value.textValue();
    }

    static long integer(JsonNode node, String field) {
        JsonNode value = node.get(field);
        require(value != null && value.isIntegralNumber() && value.canConvertToLong());
        return value.longValue();
    }

    static boolean bool(JsonNode node, String field) {
        JsonNode value = node.get(field);
        require(value != null && value.isBoolean());
        return value.booleanValue();
    }

    static UUID uuid(JsonNode node, String field) {
        String value = text(node, field);
        try {
            UUID parsed = UUID.fromString(value);
            require(parsed.version() == 4 && parsed.variant() == 2
                    && parsed.toString().equals(value));
            return parsed;
        } catch (IllegalArgumentException exception) {
            throw new InvalidResponseException();
        }
    }

    static Instant instant(JsonNode node, String field) {
        String value = text(node, field);
        require(value.endsWith("Z"));
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException exception) {
            throw new InvalidResponseException();
        }
    }

    /** Detects real connect/read timeouts, not arbitrary network I/O errors. */
    static boolean isTimeout(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof SocketTimeoutException
                    || current instanceof HttpTimeoutException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    static void require(boolean valid) {
        if (!valid) {
            throw new InvalidResponseException();
        }
    }

    /** Safe internal marker for wire failures, without the rejected value or cause. */
    static final class InvalidResponseException extends RuntimeException {
        InvalidResponseException() {
            super("The Saga response is invalid.");
        }
    }

    /** HTTP status and retry flags remain adapter details, not application types. */
    enum Failure {
        REQUEST_VALIDATION_FAILED(400, false),
        REQUEST_UNKNOWN_FIELD(400, false),
        IDEMPOTENCY_KEY_REQUIRED(400, false),
        IDEMPOTENCY_KEY_INVALID(400, false),
        RESOURCE_NOT_FOUND(404, false),
        IDEMPOTENCY_PAYLOAD_CONFLICT(409, false),
        APPLICATION_STATE_CONFLICT(409, false),
        DISBURSEMENT_CONFIRMATION_INVALID(409, false),
        CONCURRENT_UPDATE_CONFLICT(409, true),
        OTP_VERIFICATION_FAILED(422, false),
        SERVICE_TEMPORARILY_UNAVAILABLE(503, true),
        INTERNAL_PROCESSING_ERROR(500, true);

        private final int status;
        private final boolean retryable;

        Failure(int status, boolean retryable) {
            this.status = status;
            this.retryable = retryable;
        }
    }
}
