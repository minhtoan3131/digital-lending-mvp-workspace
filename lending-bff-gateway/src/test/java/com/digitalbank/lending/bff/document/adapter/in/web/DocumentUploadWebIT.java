package com.digitalbank.lending.bff.document.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.document.application.DocumentStoragePort;
import com.digitalbank.lending.bff.document.application.DocumentUploadConstraints;
import com.digitalbank.lending.bff.document.application.StoredDocument;
import com.digitalbank.lending.bff.document.application.UploadDocumentCommand;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * Protects the public multipart upload contract.
 *
 * <p>The tests verify exact success and validation responses, owner derivation
 * from the verified JWT, correlation propagation, file-size boundaries, and
 * the rule that invalid requests must not reach the storage port.</p>
 */
class DocumentUploadWebIT extends AbstractBffWebIntegrationTest {

    private static final String ENDPOINT = "/api/v1/documents";
    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    private static final String CHECKSUM =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                    + "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final Instant STORED_AT =
            Instant.parse("2026-07-25T00:00:01Z");

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DocumentStoragePort storagePort;

    @Test
    void upload_ShouldReturnExactCreatedContract_WhenRequestIsValid()
            throws Exception {
        byte[] content = new byte[]{1, 2, 3};
        given(storagePort.store(any())).willReturn(new StoredDocument(
                "DMS-OBJ-001",
                CHECKSUM,
                content.length,
                STORED_AT
        ));

        var response = mockMvc.perform(
                validRequest(
                        content,
                        "income-proof.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        JsonNode root = objectMapper.readTree(
                response.getContentAsString()
        );

        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        assertThat(response.getHeader(CORRELATION_HEADER))
                .isEqualTo(CORRELATION_ID);
        assertThat(fieldNames(root))
                .containsExactlyInAnyOrder("data", "meta");
        assertThat(fieldNames(root.get("data")))
                .containsExactlyInAnyOrder(
                        "documentId",
                        "documentType",
                        "originalFileName",
                        "contentType",
                        "sizeBytes",
                        "checksumSha256",
                        "uploadedAt"
                );
        assertThat(root.at("/data/documentId").asText())
                .isEqualTo("DMS-OBJ-001");
        assertThat(root.at("/data/documentType").asText())
                .isEqualTo("INCOME_PROOF");
        assertThat(root.at("/data/originalFileName").asText())
                .isEqualTo("income-proof.pdf");
        assertThat(root.at("/data/contentType").asText())
                .isEqualTo("application/pdf");
        assertThat(root.at("/data/sizeBytes").asLong())
                .isEqualTo(content.length);
        assertThat(root.at("/data/checksumSha256").asText())
                .isEqualTo(CHECKSUM);
        assertThat(root.at("/data/uploadedAt").asText())
                .isEqualTo(STORED_AT.toString());
        assertThat(root.at("/meta/correlationId").asText())
                .isEqualTo(CORRELATION_ID);
        assertThat(root.at("/meta/timestamp").asText()).isNotBlank();
        assertThat(root.toString())
                .doesNotContain(
                        "ownerCustomerNo",
                        "storageStatus",
                        "storageKey"
                );

        ArgumentCaptor<UploadDocumentCommand> captor =
                ArgumentCaptor.forClass(UploadDocumentCommand.class);
        then(storagePort).should().store(captor.capture());

        UploadDocumentCommand command = captor.getValue();
        assertThat(command.ownerCustomerNo()).isEqualTo("CIF000001");
        assertThat(command.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.sizeBytes()).isEqualTo(content.length);
        assertThat(command.contentSource().openStream().readAllBytes())
                .isEqualTo(content);
    }

    @Test
    void upload_ShouldGenerateAndReuseCorrelationId_WhenCorrelationIdIsMissing()
            throws Exception {
        given(storagePort.store(any())).willReturn(new StoredDocument(
                "DMS-OBJ-GENERATED-CORRELATION",
                CHECKSUM,
                1L,
                STORED_AT
        ));
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT);
        request.file(new MockMultipartFile(
                "file",
                "document.pdf",
                "application/pdf",
                new byte[]{1}
        ));
        request.file(textPart("documentType", "INCOME_PROOF"));
        request.with(SecurityTestUtils.validCustomerJwt(
                "lending.document.upload"
        ));

        var response = mockMvc.perform(request)
                .andReturn()
                .getResponse();
        JsonNode root = objectMapper.readTree(
                response.getContentAsString()
        );

        String generatedCorrelationId =
                response.getHeader(CORRELATION_HEADER);
        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        assertThat(generatedCorrelationId)
                .isNotBlank()
                .matches(
                        "[0-9a-f]{8}-[0-9a-f]{4}-"
                                + "[0-9a-f]{4}-[0-9a-f]{4}-"
                                + "[0-9a-f]{12}"
                );
        assertThat(root.at("/meta/correlationId").asText())
                .isEqualTo(generatedCorrelationId);

        ArgumentCaptor<UploadDocumentCommand> captor =
                ArgumentCaptor.forClass(UploadDocumentCommand.class);
        then(storagePort).should().store(captor.capture());
        assertThat(captor.getValue().correlationId())
                .isEqualTo(generatedCorrelationId);
    }

    @Test
    void upload_ShouldReturnValidationError_WhenFileIsMissing()
            throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT);
        request.file(textPart("documentType", "INCOME_PROOF"));
        request.header(CORRELATION_HEADER, CORRELATION_ID);
        request.with(SecurityTestUtils.validCustomerJwt(
                "lending.document.upload"
        ));

        var response = mockMvc.perform(request)
                .andReturn()
                .getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldReturnValidationError_WhenDocumentTypeIsInvalid()
            throws Exception {
        var response = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "document.pdf",
                        "application/pdf",
                        "UNKNOWN"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldReturnValidationError_WhenDocumentTypeIsMissing()
            throws Exception {
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT);
        request.file(new MockMultipartFile(
                "file",
                "document.pdf",
                "application/pdf",
                new byte[]{1}
        ));
        request.header(CORRELATION_HEADER, CORRELATION_ID);
        request.with(SecurityTestUtils.validCustomerJwt(
                "lending.document.upload"
        ));

        var response = mockMvc.perform(request)
                .andReturn()
                .getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldReturnValidationError_WhenFileIsEmpty()
            throws Exception {
        var response = mockMvc.perform(
                validRequest(
                        new byte[0],
                        "document.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldReachStoragePort_WhenFileIsOneByte()
            throws Exception {
        given(storagePort.store(any())).willReturn(new StoredDocument(
                "DMS-OBJ-ONE",
                CHECKSUM,
                1L,
                STORED_AT
        ));

        var response = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "document.png",
                        "image/png",
                        "OTHER_SUPPORTING_DOCUMENT"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        then(storagePort).should().store(any());
    }

    @Test
    void upload_ShouldReachStoragePort_WhenFileIsExactlyMaximum()
            throws Exception {
        byte[] content = new byte[
                (int) DocumentUploadConstraints.MAX_FILE_SIZE_BYTES
                ];
        given(storagePort.store(any())).willReturn(new StoredDocument(
                "DMS-OBJ-MAX",
                CHECKSUM,
                content.length,
                STORED_AT
        ));

        var response = mockMvc.perform(
                validRequest(
                        content,
                        "maximum.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertThat(response.getStatus())
                .isEqualTo(HttpStatus.CREATED.value());
        then(storagePort).should().store(any());
    }

    @Test
    void upload_ShouldReturnPayloadTooLarge_WhenFileExceedsMaximum()
            throws Exception {
        byte[] content = new byte[
                (int) DocumentUploadConstraints.MAX_FILE_SIZE_BYTES + 1
                ];

        var response = mockMvc.perform(
                validRequest(
                        content,
                        "oversize.pdf",
                        "application/pdf",
                        "INCOME_PROOF"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.PAYLOAD_TOO_LARGE,
                "DOCUMENT_TOO_LARGE",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldReturnUnsupportedMediaType_WhenMimeIsUnsupported()
            throws Exception {
        var response = mockMvc.perform(
                validRequest(
                        new byte[]{1},
                        "notes.txt",
                        "text/plain",
                        "INCOME_PROOF"
                ).with(SecurityTestUtils.validCustomerJwt(
                        "lending.document.upload"
                ))
        ).andReturn().getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "DOCUMENT_TYPE_NOT_SUPPORTED",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    @Test
    void upload_ShouldRejectClientOverride_WhenOwnerFieldIsAdded()
            throws Exception {
        MockMultipartHttpServletRequestBuilder request = validRequest(
                new byte[]{1},
                "document.pdf",
                "application/pdf",
                "INCOME_PROOF"
        );
        request.file(textPart(
                "ownerCustomerNo",
                "CIF-ATTACKER-CONTROLLED"
        ));
        request.with(SecurityTestUtils.validCustomerJwt(
                "lending.document.upload"
        ));

        var response = mockMvc.perform(request)
                .andReturn()
                .getResponse();

        assertError(
                response.getStatus(),
                response.getContentAsString(),
                HttpStatus.BAD_REQUEST,
                "REQUEST_UNKNOWN_FIELD",
                false
        );
        then(storagePort).should(never()).store(any());
    }

    private MockMultipartHttpServletRequestBuilder validRequest(
            byte[] content,
            String fileName,
            String contentType,
            String documentType
    ) {
        MockMultipartHttpServletRequestBuilder request =
                multipart(ENDPOINT);
        request.file(new MockMultipartFile(
                "file",
                fileName,
                contentType,
                content
        ));
        request.file(textPart("documentType", documentType));
        request.header(CORRELATION_HEADER, CORRELATION_ID);
        return request;
    }

    private static MockMultipartFile textPart(
            String name,
            String value
    ) {
        return new MockMultipartFile(
                name,
                "",
                MediaType.TEXT_PLAIN_VALUE,
                value.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void assertError(
            int actualStatus,
            String responseContent,
            HttpStatus expectedStatus,
            String expectedCode,
            boolean expectedRetryable
    ) throws Exception {
        ApiErrorResponse body = objectMapper.readValue(
                responseContent,
                ApiErrorResponse.class
        );

        assertThat(actualStatus).isEqualTo(expectedStatus.value());
        assertThat(body.error().code()).isEqualTo(expectedCode);
        assertThat(body.error().message()).isEqualTo(
                expectedMessage(expectedCode)
        );
        assertThat(body.error().retryable())
                .isEqualTo(expectedRetryable);
        assertThat(body.meta().correlationId())
                .isEqualTo(CORRELATION_ID);
    }

    private static String expectedMessage(String code) {
        return switch (code) {
            case "REQUEST_VALIDATION_FAILED" ->
                    "The request is invalid";
            case "REQUEST_UNKNOWN_FIELD" ->
                    "The request contains an unsupported field";
            case "DOCUMENT_TOO_LARGE" ->
                    "The document exceeds the allowed size";
            case "DOCUMENT_TYPE_NOT_SUPPORTED" ->
                    "The document content type is not supported";
            default -> throw new IllegalArgumentException(
                    "Unexpected error code: " + code
            );
        };
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        Iterator<String> iterator = node.fieldNames();
        iterator.forEachRemaining(names::add);
        return names;
    }
}
