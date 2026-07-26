package com.digitalbank.lending.simulator.dms;

import com.digitalbank.lending.simulator.platform.persistence.dms.DmsStoredOutcomeWriter;
import com.digitalbank.lending.simulator.platform.storage.dms.DmsStagedBinary;
import com.digitalbank.lending.simulator.platform.storage.dms.FileSystemDmsBinaryStorage;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Coordinates binary storage, metadata persistence, and success journaling for
 * DMS document uploads.
 *
 * <p>The service first stages the document content, verifies its actual size,
 * and promotes the binary to its final location. It then asks
 * {@link DmsStoredOutcomeWriter} to commit metadata and the success journal
 * entry in one database transaction.</p>
 *
 * <p>A database transaction cannot roll back a filesystem change. If metadata
 * or journal persistence fails after promotion, this service therefore deletes
 * the final binary on a best-effort basis before reporting failure.</p>
 *
 * <p>A successful result means that the final binary exists and the metadata
 * and {@code DMS_UPLOAD/SUCCESS} journal entry have committed.</p>
 */
@Service
public class DmsStorageService {

    private final FileSystemDmsBinaryStorage binaryStorage;
    private final DmsStoredOutcomeWriter outcomeWriter;
    private final DmsDocumentReferenceGenerator referenceGenerator;
    private final Clock clock;

    public DmsStorageService(
            FileSystemDmsBinaryStorage binaryStorage,
            DmsStoredOutcomeWriter outcomeWriter,
            DmsDocumentReferenceGenerator referenceGenerator,
            Clock clock
    ) {
        this.binaryStorage = binaryStorage;
        this.outcomeWriter = outcomeWriter;
        this.referenceGenerator = referenceGenerator;
        this.clock = clock;
    }

    /**
     * Stores one document and returns its authoritative provider result.
     *
     * <p>The declared multipart size must equal the number of bytes read from the
     * content stream. The method calculates the actual size and SHA-256 checksum
     * while streaming the content to temporary storage.</p>
     *
     * <p>The method does not retry. Repeating an upload after an uncertain outcome
     * could create a second provider object.</p>
     *
     * @param command validated document metadata, content source, and correlation ID
     * @return the stored reference, actual size, checksum, and storage time
     * @throws DmsStorageException when streaming, promotion, size validation,
     *         metadata persistence, or journaling fails
     */
    public DmsStoredObject store(DmsStoreCommand command) {
        String documentReference = referenceGenerator.nextReference();
        DmsStagedBinary stagedBinary = binaryStorage.stage(
                documentReference,
                command.contentSource()
        );

        boolean promoted = false;
        try {
            validateActualSize(
                    command.declaredSizeBytes(),
                    stagedBinary.sizeBytes()
            );

            binaryStorage.promoteToFinal(stagedBinary);
            promoted = true;

            Instant storedAt = Instant.now(clock);
            DmsObjectMetadata metadata = new DmsObjectMetadata(
                    documentReference,
                    command.ownerCustomerNo(),
                    command.documentType(),
                    command.originalFileName(),
                    command.contentType(),
                    stagedBinary.sizeBytes(),
                    stagedBinary.checksumSha256(),
                    stagedBinary.storageKey(),
                    storedAt
            );

            outcomeWriter.write(metadata, command.correlationId());

            return new DmsStoredObject(
                    documentReference,
                    stagedBinary.sizeBytes(),
                    stagedBinary.checksumSha256(),
                    storedAt
            );
        } catch (RuntimeException exception) {
            if (promoted) {
                binaryStorage.deleteFinalQuietly(stagedBinary.storageKey());
            } else {
                binaryStorage.discardStagedQuietly(stagedBinary);
            }

            if (exception instanceof DmsStorageException storageException) {
                throw storageException;
            }

            throw new DmsStorageException(
                    "Could not complete document storage",
                    exception
            );
        }
    }

    private static void validateActualSize(
            long declaredSizeBytes,
            long actualSizeBytes
    ) {
        if (declaredSizeBytes != actualSizeBytes) {
            throw new DmsStorageException(
                    "Declared document size does not match actual content"
            );
        }
    }
}
