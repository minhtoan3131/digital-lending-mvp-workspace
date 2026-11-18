package com.digitalbank.lending.simulator.platform.storage.dms;

import com.digitalbank.lending.simulator.dms.DmsContentSource;
import com.digitalbank.lending.simulator.dms.DmsStorageException;
import com.digitalbank.lending.simulator.dms.DmsUploadConstraints;
import com.digitalbank.lending.simulator.platform.runtime.SimulatorRuntimeProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Stores DMS binaries on the local filesystem. It streams content into a temporary file while
 * calculating size and SHA-256, then promotes it to the final objects directory.
 *
 * <p>It cleans the temporary file when staging fails and offers best-effort cleanup for later
 * failures. It does not store metadata, manage transactions, inspect the real file type or scan
 * for malware.</p>
 */
@Component
public class FileSystemDmsBinaryStorage {

    private static final Logger log =
            LoggerFactory.getLogger(FileSystemDmsBinaryStorage.class);
    private static final int COPY_BUFFER_SIZE = 8192;
    private static final Pattern SAFE_REFERENCE = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private final Path storageRoot;
    private final Path temporaryDirectory;
    private final Path objectsDirectory;
    private final OutputStreamFactory outputStreamFactory;

    @Autowired
    public FileSystemDmsBinaryStorage(SimulatorRuntimeProperties properties) {
        this(
                properties.dms().resolvedStorageRoot(),
                Files::newOutputStream
        );
    }

    public FileSystemDmsBinaryStorage(Path configuredRoot) {
        this(configuredRoot, Files::newOutputStream);
    }

    FileSystemDmsBinaryStorage(
            Path configuredRoot,
            OutputStreamFactory outputStreamFactory
    ) {
        this.storageRoot = configuredRoot.toAbsolutePath().normalize();
        this.temporaryDirectory = storageRoot.resolve("tmp").normalize();
        this.objectsDirectory = storageRoot.resolve("objects").normalize();
        this.outputStreamFactory = outputStreamFactory;
        prepareStorageDirectories();
    }

    /**
     * Streams content to temporary storage and calculates size and SHA-256. The temporary file is
     * deleted if staging fails. On success the caller must promote or discard the result.
     *
     * @throws IllegalArgumentException when the document reference is unsafe
     * @throws DmsStorageException when content is empty, too large or cannot be staged
     */
    public DmsStagedBinary stage(
            String documentReference,
            DmsContentSource contentSource
    ) {
        validateDocumentReference(documentReference);

        Path temporaryPath = null;
        try {
            temporaryPath = Files.createTempFile(temporaryDirectory, "dms-", ".upload");
            MessageDigest digest = createSha256Digest();
            long sizeBytes = copyAndDigest(contentSource, temporaryPath, digest);

            if (sizeBytes == 0) {
                throw new DmsStorageException("Document content must not be empty");
            }

            String storageKey = "objects/" + documentReference + ".bin";
            return new DmsStagedBinary(
                    temporaryPath,
                    storageKey,
                    sizeBytes,
                    HexFormat.of().formatHex(digest.digest())
            );
        } catch (IOException exception) {
            deletePathQuietly(temporaryPath, null);
            throw new DmsStorageException("Could not stage document content", exception);
        } catch (RuntimeException exception) {
            deletePathQuietly(temporaryPath, null);
            throw exception;
        }
    }

    /**
     * Moves staged content to its final path. It tries an atomic move first, then a regular
     * move. Existing final content is never overwritten.
     *
     * @throws DmsStorageException when the target exists or the move fails
     */
    public void promoteToFinal(DmsStagedBinary stagedBinary) {
        Path finalPath = resolveFinalPath(stagedBinary.storageKey());

        if (Files.exists(finalPath)) {
            throw new DmsStorageException("Document storage target already exists");
        }

        try {
            try {
                Files.move(
                        stagedBinary.temporaryPath(),
                        finalPath,
                        StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(stagedBinary.temporaryPath(), finalPath);
            }
        } catch (IOException exception) {
            throw new DmsStorageException("Could not promote document content", exception);
        }
    }

    /**
     * Deletes the temporary file. Failures are logged and ignored, because another failure is
     * already being handled.
     */
    public void discardStagedQuietly(DmsStagedBinary stagedBinary) {
        deletePathQuietly(stagedBinary.temporaryPath(), stagedBinary.storageKey());
    }

    /**
     * Deletes a final binary on a best-effort basis. Failures are logged and ignored.
     *
     * @throws DmsStorageException when the key resolves outside the objects directory
     */
    public void deleteFinalQuietly(String storageKey) {
        deletePathQuietly(resolveFinalPath(storageKey), storageKey);
    }

    private long copyAndDigest(
            DmsContentSource contentSource,
            Path temporaryPath,
            MessageDigest digest
    ) throws IOException {
        long sizeBytes = 0;
        byte[] buffer = new byte[COPY_BUFFER_SIZE];

        try (InputStream input = contentSource.openStream();
             OutputStream output = outputStreamFactory.open(temporaryPath)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (read == 0) {
                    continue;
                }

                sizeBytes += read;
                if (sizeBytes > DmsUploadConstraints.MAX_FILE_SIZE_BYTES) {
                    throw new DmsStorageException("Document content exceeds the allowed limit");
                }

                digest.update(buffer, 0, read);
                output.write(buffer, 0, read);
            }
        }

        return sizeBytes;
    }

    private Path resolveFinalPath(String storageKey) {
        Path finalPath = storageRoot.resolve(storageKey).normalize();
        if (!finalPath.startsWith(objectsDirectory)) {
            throw new DmsStorageException("Document storage key is invalid");
        }
        return finalPath;
    }

    private void prepareStorageDirectories() {
        try {
            Files.createDirectories(temporaryDirectory);
            Files.createDirectories(objectsDirectory);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not prepare DMS storage directories", exception);
        }
    }

    private static MessageDigest createSha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private static void validateDocumentReference(String documentReference) {
        if (documentReference == null
                || !SAFE_REFERENCE.matcher(documentReference).matches()) {
            throw new IllegalArgumentException("documentReference is invalid");
        }
    }

    private static void deletePathQuietly(Path path, String storageKey) {
        if (path == null) {
            return;
        }

        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            log.warn("DMS binary cleanup failed. storageKey={}", storageKey);
        }
    }

    @FunctionalInterface
    interface OutputStreamFactory {

        OutputStream open(Path path) throws IOException;
    }
}
