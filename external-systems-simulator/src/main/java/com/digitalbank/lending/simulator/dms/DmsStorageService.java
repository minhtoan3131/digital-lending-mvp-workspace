package com.digitalbank.lending.simulator.dms;

import com.digitalbank.lending.simulator.platform.persistence.dms.DmsObjectMetadataWriter;
import com.digitalbank.lending.simulator.platform.storage.dms.FileSystemDmsBinaryStorage;
import com.digitalbank.lending.simulator.platform.storage.dms.DmsStagedBinary;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class DmsStorageService {

    private final FileSystemDmsBinaryStorage binaryStorage;
    private final DmsObjectMetadataWriter metadataWriter;
    private final DmsDocumentReferenceGenerator referenceGenerator;
    private final Clock clock;

    public DmsStorageService(
            FileSystemDmsBinaryStorage binaryStorage,
            DmsObjectMetadataWriter metadataWriter,
            DmsDocumentReferenceGenerator referenceGenerator,
            Clock clock
    ) {
        this.binaryStorage = binaryStorage;
        this.metadataWriter = metadataWriter;
        this.referenceGenerator = referenceGenerator;
        this.clock = clock;
    }

    public DmsStoredObject store(DmsStoreCommand command) {
        String documentReference = referenceGenerator.nextReference();
        DmsStagedBinary stagedBinary = binaryStorage.stage(
                documentReference,
                command.contentSource()
        );

        boolean promoted = false;
        try {
            validateActualSize(command.declaredSizeBytes(), stagedBinary.sizeBytes());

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

            metadataWriter.write(metadata);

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

            throw new DmsStorageException("Could not store document metadata", exception);
        }
    }

    private static void validateActualSize(long declaredSizeBytes, long actualSizeBytes) {
        if (declaredSizeBytes != actualSizeBytes) {
            throw new DmsStorageException("Declared document size does not match actual content");
        }
    }
}
