package com.digitalbank.lending.bff.platform.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.bff.document.application.DocumentStorageTimeoutException;
import com.digitalbank.lending.bff.platform.correlation.CorrelationContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Protects public error mappings that cannot be exercised only through normal
 * controller validation.
 *
 * <p>The tests cover multipart parser size failures and DMS timeout mapping,
 * including status, retryability, correlation ID, and timestamp.</p>
 */
class DocumentUploadErrorHandlerTest {

    private static final Instant NOW =
            Instant.parse("2026-07-25T00:00:00Z");

    @Test
    void maxUploadSizeExceeded_shouldMapToPublicPayloadTooLarge() {
        BffGlobalExceptionHandler handler =
                new BffGlobalExceptionHandler(
                        Clock.fixed(NOW, ZoneOffset.UTC)
                );
        MockHttpServletRequest request =
                new MockHttpServletRequest();
        request.setAttribute(
                CorrelationContext.REQUEST_ATTRIBUTE,
                "11111111-1111-4111-8111-111111111111"
        );

        var response = handler.handleMaxUploadSizeExceeded(
                new MaxUploadSizeExceededException(10_485_760L),
                request
        );

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code())
                .isEqualTo("DOCUMENT_TOO_LARGE");
        assertThat(response.getBody().error().retryable()).isFalse();
        assertThat(response.getBody().meta().timestamp())
                .isEqualTo(NOW);
    }

    @Test
    void documentStorageTimeout_ShouldReturnGatewayTimeout_WhenDmsTimesOut() {
        BffGlobalExceptionHandler handler = new BffGlobalExceptionHandler(Clock.fixed(NOW, ZoneOffset.UTC));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(
                CorrelationContext.REQUEST_ATTRIBUTE,
                "11111111-1111-4111-8111-111111111111"
        );

        var response = handler.handleDocumentStorageTimeout(
                new DocumentStorageTimeoutException(),
                request
        );

        assertThat(response.getStatusCode())
                .isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code())
                .isEqualTo("UPSTREAM_TIMEOUT");
        assertThat(response.getBody().error().message())
                .isEqualTo("The upstream service timed out");
        assertThat(response.getBody().error().retryable()).isTrue();
        assertThat(response.getBody().meta().correlationId())
                .isEqualTo(
                        "11111111-1111-4111-8111-111111111111"
                );
        assertThat(response.getBody().meta().timestamp())
                .isEqualTo(NOW);
    }

}
