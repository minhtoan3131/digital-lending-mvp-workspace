package com.digitalbank.lending.simulator.platform.storage.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.dms.DmsStorageException;
import com.digitalbank.lending.simulator.dms.DmsUploadConstraints;
import java.io.ByteArrayInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSystemDmsBinaryStorageTest {

    @TempDir
    Path storageRoot;

    @Test
    void stageAndPromote_ShouldStoreBytesAndChecksum_WhenContentIsValid() throws Exception {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);

        DmsStagedBinary staged = storage.stage(
                "DMS-OBJ-test",
                () -> new ByteArrayInputStream(content)
        );
        storage.promoteToFinal(staged);

        Path finalPath = storageRoot.resolve(staged.storageKey());

        assertThat(Files.readAllBytes(finalPath)).isEqualTo(content);
        assertThat(staged.sizeBytes()).isEqualTo(5);
        assertThat(staged.checksumSha256()).isEqualTo(
                "2cf24dba5fb0a30e26e83b2ac5b9e29e"
                        + "1b161e5c1fa7425e73043362938b9824"
        );
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void stageAndPromote_ShouldAcceptContent_WhenActualSizeIsOneByte()
            throws Exception {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);
        byte[] content = new byte[]{0x2A};

        DmsStagedBinary staged = storage.stage(
                "DMS-OBJ-one-byte",
                () -> new ByteArrayInputStream(content)
        );
        storage.promoteToFinal(staged);

        assertThat(staged.sizeBytes()).isEqualTo(1);
        assertThat(Files.readAllBytes(storageRoot.resolve(staged.storageKey())))
                .containsExactly(content);
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldRejectAndCleanTemporaryFile_WhenActualContentIsTooLarge() {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);
        byte[] oversized = new byte[(int) DmsUploadConstraints.MAX_FILE_SIZE_BYTES + 1];

        assertThatThrownBy(() -> storage.stage(
                "DMS-OBJ-oversized",
                () -> new ByteArrayInputStream(oversized)
        ))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Document content exceeds the allowed limit");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldAcceptContent_WhenActualSizeEqualsMaximum() throws Exception {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);
        byte[] maximum = new byte[(int) DmsUploadConstraints.MAX_FILE_SIZE_BYTES];

        DmsStagedBinary staged = storage.stage(
                "DMS-OBJ-maximum",
                () -> new ByteArrayInputStream(maximum)
        );
        storage.promoteToFinal(staged);

        assertThat(staged.sizeBytes())
                .isEqualTo(DmsUploadConstraints.MAX_FILE_SIZE_BYTES);
        assertThat(Files.size(storageRoot.resolve(staged.storageKey())))
                .isEqualTo(DmsUploadConstraints.MAX_FILE_SIZE_BYTES);
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldRejectAndCleanTemporaryFile_WhenContentIsEmpty() {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);

        assertThatThrownBy(() -> storage.stage(
                "DMS-OBJ-empty",
                () -> new ByteArrayInputStream(new byte[0])
        ))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Document content must not be empty");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldCleanTemporaryFile_WhenContentStreamCannotOpen() {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);

        assertThatThrownBy(() -> storage.stage(
                "DMS-OBJ-stream-failure",
                () -> {
                    throw new IOException("Test stream failure");
                }
        ))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not stage document content");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldCleanPartiallyWrittenFile_WhenContentStreamFailsMidway() {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);

        assertThatThrownBy(() -> storage.stage(
                "DMS-OBJ-midstream-failure",
                FailingAfterFirstChunkInputStream::new
        ))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not stage document content");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldCleanPartiallyWrittenFile_WhenFilesystemWriteFails() {
        FileSystemDmsBinaryStorage storage = new FileSystemDmsBinaryStorage(
                storageRoot,
                path -> failingAfterFirstByte(Files.newOutputStream(path))
        );

        assertThatThrownBy(() -> storage.stage(
                "DMS-OBJ-write-failure",
                () -> new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8))
        ))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not stage document content");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void stage_ShouldRejectReference_WhenReferenceContainsPathTraversal() {
        FileSystemDmsBinaryStorage storage =
                new FileSystemDmsBinaryStorage(storageRoot);

        assertThatThrownBy(() -> storage.stage(
                "../../escape",
                () -> new ByteArrayInputStream(new byte[]{0x2A})
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("documentReference is invalid");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
        assertThat(storageRoot.getParent().resolve("escape.bin")).doesNotExist();
    }

    private static final class FailingAfterFirstChunkInputStream extends InputStream {

        private boolean firstChunkReturned;

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (firstChunkReturned) {
                throw new IOException("Test midstream failure");
            }

            firstChunkReturned = true;
            buffer[offset] = 0x2A;
            return 1;
        }

        @Override
        public int read() throws IOException {
            if (firstChunkReturned) {
                throw new IOException("Test midstream failure");
            }

            firstChunkReturned = true;
            return 0x2A;
        }
    }

    private static OutputStream failingAfterFirstByte(OutputStream delegate) {
        return new FilterOutputStream(delegate) {
            @Override
            public void write(byte[] buffer, int offset, int length)
                    throws IOException {
                out.write(buffer, offset, 1);
                throw new IOException("Test filesystem write failure");
            }
        };
    }
}
