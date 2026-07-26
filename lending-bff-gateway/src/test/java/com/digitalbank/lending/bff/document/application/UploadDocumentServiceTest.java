package com.digitalbank.lending.bff.document.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Protects application-level upload result composition.
 *
 * <p>The service must pass the original command to storage and combine
 * authoritative storage data with the accepted request metadata.</p>
 */
class UploadDocumentServiceTest {

    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    private static final Instant REQUEST_TIME =
            Instant.parse("2026-07-25T00:00:00Z");
    private static final Instant STORED_AT =
            Instant.parse("2026-07-25T00:00:01Z");
    private static final String CHECKSUM =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                    + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    @Test
    void upload_shouldPassCommandAndComposePublicResult() {
        AtomicReference<UploadDocumentCommand> received =
                new AtomicReference<>();
        DocumentStoragePort port = command -> {
            received.set(command);
            return new StoredDocument(
                    "DMS-OBJ-001",
                    CHECKSUM,
                    3L,
                    STORED_AT
            );
        };
        UploadDocumentService service = new UploadDocumentService(port);
        UploadDocumentCommand command = command();

        DocumentUploadResult result = service.upload(command);

        assertThat(received.get()).isSameAs(command);
        assertThat(received.get().ownerCustomerNo())
                .isEqualTo("CIF000001");
        assertThat(result.documentId()).isEqualTo("DMS-OBJ-001");
        assertThat(result.documentType())
                .isEqualTo(DocumentType.INCOME_PROOF);
        assertThat(result.originalFileName())
                .isEqualTo("income-proof.pdf");
        assertThat(result.contentType()).isEqualTo("application/pdf");
        assertThat(result.sizeBytes()).isEqualTo(3L);
        assertThat(result.checksumSha256()).isEqualTo(CHECKSUM);
        assertThat(result.uploadedAt()).isEqualTo(STORED_AT);
        assertThat(result.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(result.timestamp()).isEqualTo(REQUEST_TIME);
    }

    private static UploadDocumentCommand command() {
        byte[] content = new byte[]{1, 2, 3};

        return new UploadDocumentCommand(
                "CIF000001",
                DocumentType.INCOME_PROOF,
                "income-proof.pdf",
                "application/pdf",
                content.length,
                () -> new ByteArrayInputStream(content),
                CORRELATION_ID,
                REQUEST_TIME
        );
    }
}
