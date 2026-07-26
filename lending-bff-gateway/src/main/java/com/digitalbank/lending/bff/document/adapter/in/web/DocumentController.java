package com.digitalbank.lending.bff.document.adapter.in.web;

import com.digitalbank.lending.bff.document.application.DocumentType;
import com.digitalbank.lending.bff.document.application.DocumentUploadConstraints;
import com.digitalbank.lending.bff.document.application.DocumentUploadResult;
import com.digitalbank.lending.bff.document.application.UploadDocumentCommand;
import com.digitalbank.lending.bff.document.application.UploadDocumentService;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import java.util.HashSet;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/**
 * Provides the public customer API for document uploads.
 *
 * <p>The controller accepts only the {@code file} and {@code documentType}
 * multipart fields. It validates HTTP-level data, removes client path
 * components from the original file name, and derives document ownership from
 * the verified Customer JWT.</p>
 *
 * <p>The file is passed to the application as a stream source. The controller
 * does not load the whole document into a byte array and does not call DMS
 * directly.</p>
 */
@RestController
public final class DocumentController {

    private static final Set<String> ALLOWED_MULTIPART_FIELDS = Set.of(
            "file",
            "documentType"
    );

    private final CustomerRequestContextFactory contextFactory;
    private final UploadDocumentService uploadService;

    public DocumentController(
            CustomerRequestContextFactory contextFactory,
            UploadDocumentService uploadService
    ) {
        this.contextFactory = contextFactory;
        this.uploadService = uploadService;
    }

    /**
     * Validates and uploads one document for the authenticated customer.
     *
     * @param file non-empty document content within the public size limit
     * @param rawDocumentType document type received from the multipart request
     * @param authentication verified Customer JWT authentication
     * @param request current multipart request with correlation metadata
     * @return HTTP 201 with the confirmed document data
     * @throws DocumentUploadRequestException when a multipart field or value is invalid
     */
    @PostMapping(
            path = "/api/v1/documents",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<DocumentUploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestPart("documentType") String rawDocumentType,
            JwtAuthenticationToken authentication,
            MultipartHttpServletRequest request
    ) {
        validateMultipartFields(request);

        DocumentType documentType = parseDocumentType(rawDocumentType);
        validateFileSize(file);
        String contentType = normalizeContentType(file.getContentType());
        String originalFileName = normalizeOriginalFileName(
                file.getOriginalFilename()
        );

        RequestContext context = contextFactory.create(
                authentication,
                request
        );

        UploadDocumentCommand command = new UploadDocumentCommand(
                context.customerIdentity().cifCode(),
                documentType,
                originalFileName,
                contentType,
                file.getSize(),
                file::getInputStream,
                context.correlationId(),
                context.requestTime()
        );

        DocumentUploadResult result = uploadService.upload(command);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(DocumentUploadResponse.from(result));
    }

    private static void validateMultipartFields(
            MultipartHttpServletRequest request
    ) {
        Set<String> actualFields = new HashSet<>(
                request.getParameterMap().keySet()
        );
        actualFields.addAll(request.getMultiFileMap().keySet());

        if (!ALLOWED_MULTIPART_FIELDS.containsAll(actualFields)) {
            throw DocumentUploadRequestException.unknownField();
        }
    }

    private static DocumentType parseDocumentType(String rawDocumentType) {
        if (rawDocumentType == null || rawDocumentType.isBlank()) {
            throw DocumentUploadRequestException.invalidRequest();
        }

        try {
            return DocumentType.valueOf(rawDocumentType.trim());
        } catch (IllegalArgumentException exception) {
            throw DocumentUploadRequestException.invalidRequest();
        }
    }

    private static void validateFileSize(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw DocumentUploadRequestException.invalidRequest();
        }

        if (file.getSize()
                > DocumentUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw DocumentUploadRequestException.documentTooLarge();
        }
    }

    private static String normalizeContentType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            throw DocumentUploadRequestException
                    .unsupportedContentType();
        }

        try {
            MediaType parsed = MediaType.parseMediaType(rawContentType);
            String normalized =
                    parsed.getType() + "/" + parsed.getSubtype();

            if (!DocumentUploadConstraints
                    .isAllowedContentType(normalized)) {
                throw DocumentUploadRequestException
                        .unsupportedContentType();
            }

            return normalized;
        } catch (InvalidMediaTypeException exception) {
            throw DocumentUploadRequestException
                    .unsupportedContentType();
        }
    }

    private static String normalizeOriginalFileName(String rawFileName) {
        if (rawFileName == null || rawFileName.isBlank()) {
            throw DocumentUploadRequestException.invalidRequest();
        }

        String slashNormalized = rawFileName.replace('\\', '/');
        int lastSlash = slashNormalized.lastIndexOf('/');
        String baseName = slashNormalized
                .substring(lastSlash + 1)
                .trim();

        if (baseName.isBlank()
                || baseName.length() > 255
                || baseName.chars().anyMatch(character -> character < 32)) {
            throw DocumentUploadRequestException.invalidRequest();
        }

        return baseName;
    }
}
