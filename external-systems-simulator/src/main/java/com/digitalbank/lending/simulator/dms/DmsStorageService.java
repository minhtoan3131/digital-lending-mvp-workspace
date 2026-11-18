package com.digitalbank.lending.simulator.dms;

import com.digitalbank.lending.simulator.platform.persistence.dms.DmsStoredOutcomeWriter;
import com.digitalbank.lending.simulator.platform.storage.dms.DmsStagedBinary;
import com.digitalbank.lending.simulator.platform.storage.dms.FileSystemDmsBinaryStorage;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Coordinates binary storage, metadata and the success journal for an upload.
 *
 * <p>It stages the content, checks the real size and promotes the binary to its final place.
 * Then {@link DmsStoredOutcomeWriter} commits metadata and the journal entry in one
 * transaction.</p>
 *
 * <p>A database rollback cannot undo a file move. If the commit fails after promotion, this
 * service deletes the final binary on a best-effort basis.</p>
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
     * Stores one document. The declared size must equal the bytes read. It does not retry,
     * because repeating an uncertain upload could create a second object.
     *
     * @throws DmsStorageException when streaming, promotion, size check, metadata or journaling
     * fails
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
