package com.digitalbank.lending.simulator.dms;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Exposes the provider-facing DMS document upload endpoint.
 *
 * <p>The controller validates and normalizes multipart data at the HTTP
 * boundary, then converts it into a framework-independent storage command.
 * The file content is passed as a stream and is not loaded into a complete
 * byte array.</p>
 *
 * <p>Authentication and the {@code simulator.dms.write} scope are enforced by
 * the Simulator security filter chain before this controller is called.</p>
 */
@RestController
public final class DmsObjectController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";

    private final DmsStorageService storageService;

    public DmsObjectController(DmsStorageService storageService) {
        this.storageService = storageService;
    }

    /**
     * Stores one document received through the provider multipart contract.
     *
     * <p>The method accepts only supported document types and declared content
     * types. It removes path fragments from the original filename before creating
     * the storage command. The correlation ID is preserved for the success
     * journal entry.</p>
     *
     * @param file document content and multipart file metadata
     * @param documentType provider document type
     * @param ownerCustomerNo verified customer number supplied by the BFF
     * @param correlationId correlation ID propagated from the BFF
     * @return {@code 201 Created} with the provider storage result
     * @throws DmsProviderRequestException when multipart data violates the provider contract
     * @throws DmsStorageException when the document cannot be stored completely
     */
    @PostMapping(
            path = "/simulator/v1/dms/objects",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<DmsUploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestPart("documentType") String documentType,
            @RequestPart("ownerCustomerNo") String ownerCustomerNo,
            @RequestHeader(CORRELATION_HEADER) UUID correlationId
    ) {
        DmsStoreCommand command = toCommand(
                file,
                documentType,
                ownerCustomerNo,
                correlationId
        );

        DmsStoredObject storedObject = storageService.store(command);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(DmsUploadResponse.from(storedObject));
    }

    private static DmsStoreCommand toCommand(
            MultipartFile file,
            String rawDocumentType,
            String rawOwnerCustomerNo,
            UUID correlationId
    ) {
        validateFileSize(file);

        String contentType = normalizeContentType(file.getContentType());
        String originalFileName = normalizeOriginalFileName(
                file.getOriginalFilename()
        );
        String ownerCustomerNo = normalizeOwnerCustomerNo(
                rawOwnerCustomerNo
        );
        DmsDocumentType documentType = parseDocumentType(rawDocumentType);

        return new DmsStoreCommand(
                correlationId,
                ownerCustomerNo,
                documentType,
                originalFileName,
                contentType,
                file.getSize(),
                file::getInputStream
        );
    }

    private static void validateFileSize(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw DmsProviderRequestException.invalidRequest();
        }

        if (file.getSize() > DmsUploadConstraints.MAX_FILE_SIZE_BYTES) {
            throw DmsProviderRequestException.documentTooLarge();
        }
    }

    private static String normalizeContentType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            throw DmsProviderRequestException.unsupportedContentType();
        }

        try {
            MediaType mediaType = MediaType.parseMediaType(rawContentType);
            String normalized = mediaType.getType() + "/" + mediaType.getSubtype();

            if (!DmsUploadConstraints.isAllowedContentType(normalized)) {
                throw DmsProviderRequestException.unsupportedContentType();
            }

            return normalized;
        } catch (InvalidMediaTypeException exception) {
            throw DmsProviderRequestException.unsupportedContentType();
        }
    }

    private static String normalizeOriginalFileName(String rawFileName) {
        if (rawFileName == null || rawFileName.isBlank()) {
            throw DmsProviderRequestException.invalidRequest();
        }

        String slashNormalized = rawFileName.replace('\\', '/');
        int lastSlash = slashNormalized.lastIndexOf('/');
        String baseName = slashNormalized
                .substring(lastSlash + 1)
                .trim();

        if (baseName.isBlank()
                || baseName.length() > 255
                || baseName.chars().anyMatch(character -> character < 32)) {
            throw DmsProviderRequestException.invalidRequest();
        }

        return baseName;
    }

    private static String normalizeOwnerCustomerNo(String rawOwnerCustomerNo) {
        if (rawOwnerCustomerNo == null) {
            throw DmsProviderRequestException.invalidRequest();
        }

        String normalized = rawOwnerCustomerNo.trim();
        if (normalized.isBlank() || normalized.length() > 64) {
            throw DmsProviderRequestException.invalidRequest();
        }

        return normalized;
    }

    private static DmsDocumentType parseDocumentType(String rawDocumentType) {
        if (rawDocumentType == null || rawDocumentType.isBlank()) {
            throw DmsProviderRequestException.invalidRequest();
        }

        try {
            return DmsDocumentType.valueOf(rawDocumentType.trim());
        } catch (IllegalArgumentException exception) {
            throw DmsProviderRequestException.invalidRequest();
        }
    }
}
