package com.digitalbank.lending.simulator.platform.storage.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.digitalbank.lending.simulator.dms.DmsDocumentReferenceGenerator;
import com.digitalbank.lending.simulator.dms.DmsDocumentType;
import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import com.digitalbank.lending.simulator.dms.DmsStorageException;
import com.digitalbank.lending.simulator.dms.DmsStorageService;
import com.digitalbank.lending.simulator.dms.DmsStoreCommand;
import com.digitalbank.lending.simulator.dms.DmsStoredObject;
import com.digitalbank.lending.simulator.platform.persistence.dms.DmsObjectMetadataWriter;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class DmsStorageServiceTest {

    private static final String REFERENCE = "DMS-OBJ-fixed";
    private static final Instant STORED_AT = Instant.parse("2026-07-17T00:00:00Z");

    @TempDir
    Path storageRoot;

    @Mock
    DmsObjectMetadataWriter metadataWriter;

    @Mock
    DmsDocumentReferenceGenerator referenceGenerator;

    private DmsStorageService service;

    @BeforeEach
    void setUp() {
        when(referenceGenerator.nextReference()).thenReturn(REFERENCE);

        service = new DmsStorageService(
                new FileSystemDmsBinaryStorage(storageRoot),
                metadataWriter,
                referenceGenerator,
                Clock.fixed(STORED_AT, ZoneOffset.UTC)
        );
    }

    @Test
    void store_ShouldCreateFinalBinaryAndMetadata_WhenInputIsValid() throws Exception {
        DmsStoredObject result = service.store(validCommand(5));

        ArgumentCaptor<DmsObjectMetadata> metadataCaptor =
                ArgumentCaptor.forClass(DmsObjectMetadata.class);
        verify(metadataWriter).write(metadataCaptor.capture());

        DmsObjectMetadata metadata = metadataCaptor.getValue();
        Path finalPath = storageRoot.resolve(metadata.storageKey());

        assertThat(result.documentReference()).isEqualTo(REFERENCE);
        assertThat(result.sizeBytes()).isEqualTo(5);
        assertThat(result.storedAt()).isEqualTo(STORED_AT);
        assertThat(metadata.ownerCustomerNo()).isEqualTo("CIF000001");
        assertThat(metadata.documentType()).isEqualTo(DmsDocumentType.INCOME_PROOF);
        assertThat(Files.readString(finalPath)).isEqualTo("hello");
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void store_ShouldDeleteFinalBinary_WhenMetadataWriteFails() {
        doThrow(new DataIntegrityViolationException("duplicate reference"))
                .when(metadataWriter)
                .write(any(DmsObjectMetadata.class));

        assertThatThrownBy(() -> service.store(validCommand(5)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not store document metadata");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void store_ShouldDiscardTemporaryBinary_WhenDeclaredSizeDoesNotMatch() {
        assertThatThrownBy(() -> service.store(validCommand(6)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Declared document size does not match actual content");

        verify(metadataWriter, never()).write(any());
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void store_ShouldKeepExistingFinalFileAndDiscardTemporaryFile_WhenPromoteFails()
            throws Exception {
        Path existingFinal = storageRoot.resolve("objects/" + REFERENCE + ".bin");
        Files.writeString(existingFinal, "existing");

        assertThatThrownBy(() -> service.store(validCommand(5)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Document storage target already exists");

        verify(metadataWriter, never()).write(any());
        assertThat(Files.readString(existingFinal)).isEqualTo("existing");
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void store_ShouldUseGeneratedReferenceForPath_WhenFilenameContainsPathFragments()
            throws Exception {
        DmsStoredObject result = service.store(validCommand(5, "../../income.pdf"));

        ArgumentCaptor<DmsObjectMetadata> metadataCaptor =
                ArgumentCaptor.forClass(DmsObjectMetadata.class);
        verify(metadataWriter).write(metadataCaptor.capture());

        DmsObjectMetadata metadata = metadataCaptor.getValue();
        Path expectedFinalPath = storageRoot.resolve(
                "objects/" + result.documentReference() + ".bin"
        );

        assertThat(Files.readString(expectedFinalPath)).isEqualTo("hello");
        assertThat(metadata.originalFileName()).isEqualTo("../../income.pdf");
        assertThat(metadata.storageKey())
                .isEqualTo("objects/" + REFERENCE + ".bin");
        assertThat(storageRoot.resolve("income.pdf")).doesNotExist();
        assertThat(storageRoot.getParent().resolve("income.pdf")).doesNotExist();
    }

    private static DmsStoreCommand validCommand(long declaredSizeBytes) {
        return validCommand(declaredSizeBytes, "income.pdf");
    }

    private static DmsStoreCommand validCommand(
            long declaredSizeBytes,
            String originalFileName
    ) {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        return new DmsStoreCommand(
                "CIF000001",
                DmsDocumentType.INCOME_PROOF,
                originalFileName,
                "application/pdf",
                declaredSizeBytes,
                () -> new ByteArrayInputStream(content)
        );
    }
}
