package com.digitalbank.lending.simulator.platform.storage.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.digitalbank.lending.simulator.platform.persistence.dms.DmsStoredOutcomeWriter;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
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
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Instant STORED_AT =
            Instant.parse("2026-07-17T00:00:00Z");

    @TempDir
    Path storageRoot;

    @Mock
    DmsStoredOutcomeWriter outcomeWriter;

    @Mock
    DmsDocumentReferenceGenerator referenceGenerator;

    private DmsStorageService service;

    @BeforeEach
    void setUp() {
        when(referenceGenerator.nextReference()).thenReturn(REFERENCE);

        service = new DmsStorageService(
                new FileSystemDmsBinaryStorage(storageRoot),
                outcomeWriter,
                referenceGenerator,
                Clock.fixed(STORED_AT, ZoneOffset.UTC)
        );
    }

    @Test
    void store_ShouldCreateFinalBinaryAndOutcome_WhenInputIsValid()
            throws Exception {
        DmsStoredObject result = service.store(validCommand(5));

        ArgumentCaptor<DmsObjectMetadata> metadataCaptor =
                ArgumentCaptor.forClass(DmsObjectMetadata.class);
        verify(outcomeWriter).write(
                metadataCaptor.capture(),
                eq(CORRELATION_ID)
        );

        DmsObjectMetadata metadata = metadataCaptor.getValue();
        Path finalPath = storageRoot.resolve(metadata.storageKey());

        assertThat(result.documentReference()).isEqualTo(REFERENCE);
        assertThat(result.sizeBytes()).isEqualTo(5);
        assertThat(result.storedAt()).isEqualTo(STORED_AT);
        assertThat(metadata.ownerCustomerNo()).isEqualTo("CIF000001");
        assertThat(metadata.documentType())
                .isEqualTo(DmsDocumentType.INCOME_PROOF);
        assertThat(Files.readString(finalPath)).isEqualTo("hello");
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void store_ShouldDeleteFinalBinary_WhenOutcomeWriteFails() {
        doThrow(new DataIntegrityViolationException("forced outcome failure"))
                .when(outcomeWriter)
                .write(any(DmsObjectMetadata.class), eq(CORRELATION_ID));

        assertThatThrownBy(() -> service.store(validCommand(5)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not complete document storage");

        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void store_ShouldDiscardTemporaryBinary_WhenDeclaredSizeDoesNotMatch() {
        assertThatThrownBy(() -> service.store(validCommand(6)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage(
                        "Declared document size does not match actual content"
                );

        verify(outcomeWriter, never()).write(any(), any());
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(storageRoot.resolve("objects")).isEmptyDirectory();
    }

    @Test
    void store_ShouldKeepExistingFinalFile_WhenPromoteFails()
            throws Exception {
        Path existingFinal = storageRoot.resolve(
                "objects/" + REFERENCE + ".bin"
        );
        Files.writeString(existingFinal, "existing");

        assertThatThrownBy(() -> service.store(validCommand(5)))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Document storage target already exists");

        verify(outcomeWriter, never()).write(any(), any());
        assertThat(Files.readString(existingFinal)).isEqualTo("existing");
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
    }

    @Test
    void store_ShouldUseGeneratedReference_WhenFilenameHasPathFragments()
            throws Exception {
        DmsStoredObject result = service.store(
                validCommand(5, "../../income.pdf")
        );

        ArgumentCaptor<DmsObjectMetadata> metadataCaptor =
                ArgumentCaptor.forClass(DmsObjectMetadata.class);
        verify(outcomeWriter).write(
                metadataCaptor.capture(),
                eq(CORRELATION_ID)
        );

        DmsObjectMetadata metadata = metadataCaptor.getValue();
        Path expectedFinalPath = storageRoot.resolve(
                "objects/" + result.documentReference() + ".bin"
        );

        assertThat(Files.readString(expectedFinalPath)).isEqualTo("hello");
        assertThat(metadata.originalFileName()).isEqualTo("../../income.pdf");
        assertThat(metadata.storageKey())
                .isEqualTo("objects/" + REFERENCE + ".bin");
        assertThat(storageRoot.resolve("income.pdf")).doesNotExist();
        assertThat(storageRoot.getParent().resolve("income.pdf"))
                .doesNotExist();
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
                CORRELATION_ID,
                "CIF000001",
                DmsDocumentType.INCOME_PROOF,
                originalFileName,
                "application/pdf",
                declaredSizeBytes,
                () -> new ByteArrayInputStream(content)
        );
    }
}
