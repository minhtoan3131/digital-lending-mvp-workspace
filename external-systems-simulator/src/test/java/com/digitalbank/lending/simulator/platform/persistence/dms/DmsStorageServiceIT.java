package com.digitalbank.lending.simulator.platform.storage.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.dms.DmsDocumentReferenceGenerator;
import com.digitalbank.lending.simulator.dms.DmsDocumentType;
import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import com.digitalbank.lending.simulator.dms.DmsStorageException;
import com.digitalbank.lending.simulator.dms.DmsStorageService;
import com.digitalbank.lending.simulator.dms.DmsStoreCommand;
import com.digitalbank.lending.simulator.dms.DmsStoredObject;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.digitalbank.lending.simulator.platform.persistence.dms.DmsObjectMetadataStore;
import com.digitalbank.lending.simulator.platform.persistence.dms.DmsObjectMetadataWriter;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.digitalbank.lending.simulator.platform.persistence.dms.DmsStoredOutcomeWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

class DmsStorageServiceIT extends AbstractSimulatorSpringBootIT {

    private static final String REFERENCE = "DMS-OBJ-integration";
    private static final String EXISTING_REFERENCE = "DMS-OBJ-existing-row";
    private static final Instant STORED_AT = Instant.parse("2026-07-17T00:00:00Z");
    private static final String HELLO_SHA256 =
            "2cf24dba5fb0a30e26e83b2ac5b9e29e"
                    + "1b161e5c1fa7425e73043362938b9824";

    @TempDir
    Path storageRoot;

    @Autowired
    private DmsStoredOutcomeWriter outcomeWriter;

    @Autowired
    private SimulatorCallJournalService journalService;

    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Autowired
    private DmsObjectMetadataStore metadataStore;

    @Test
    void store_ShouldCommitMatchingBinaryAndMetadata_WhenInputIsValid()
            throws Exception {
        DmsStorageService service = service(() -> REFERENCE);

        DmsStoredObject result = service.store(validCommand());

        DmsObjectMetadata metadata = metadataStore
                .findByReference(REFERENCE)
                .orElseThrow();
        Path finalPath = storageRoot.resolve(metadata.storageKey());

        assertThat(result.documentReference()).isEqualTo(REFERENCE);
        assertThat(result.sizeBytes()).isEqualTo(5);
        assertThat(result.checksumSha256()).isEqualTo(HELLO_SHA256);
        assertThat(Files.readString(finalPath)).isEqualTo("hello");
        assertThat(Files.size(finalPath)).isEqualTo(metadata.sizeBytes());
        assertThat(metadata.checksumSha256()).isEqualTo(result.checksumSha256());
        assertThat(metadata.storageKey()).isEqualTo("objects/" + REFERENCE + ".bin");
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.callName()).isEqualTo("DMS_UPLOAD");
                    assertThat(entry.correlationId()).isEqualTo(CORRELATION_ID);
                    assertThat(entry.operationId()).isEqualTo(REFERENCE);
                    assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
                    assertThat(entry.detail()).isNull();
                });

    }

    @Test
    void store_ShouldDeletePromotedBinary_WhenDatabaseConstraintFails() {
        metadataStore.saveAndFlush(existingMetadataWithConflictingStorageKey());
        DmsStorageService service = service(() -> REFERENCE);

        assertThatThrownBy(() -> service.store(validCommand()))
                .isInstanceOf(DmsStorageException.class)
                .hasMessage("Could not complete document storage");

        assertThat(storageRoot.resolve("objects/" + REFERENCE + ".bin"))
                .doesNotExist();
        assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
        assertThat(metadataStore.count()).isEqualTo(1);
        assertThat(metadataStore.findByReference(REFERENCE)).isEmpty();
        assertThat(metadataStore.findByReference(EXISTING_REFERENCE))
                .contains(existingMetadataWithConflictingStorageKey());
        assertThat(journalService.listAll()).isEmpty();

    }

    @Test
    void store_ShouldCreateIndependentObjects_WhenTwoUploadsRunConcurrently()
            throws Exception {
        AtomicInteger sequence = new AtomicInteger();
        DmsStorageService service = service(
                () -> "DMS-OBJ-concurrent-" + sequence.incrementAndGet()
        );
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<DmsStoredObject> first = executor.submit(
                    () -> service.store(validCommand())
            );
            Future<DmsStoredObject> second = executor.submit(
                    () -> service.store(validCommand())
            );

            DmsStoredObject firstResult = first.get(10, TimeUnit.SECONDS);
            DmsStoredObject secondResult = second.get(10, TimeUnit.SECONDS);

            assertThat(firstResult.documentReference())
                    .isNotEqualTo(secondResult.documentReference());
            assertThat(metadataStore.count()).isEqualTo(2);
            assertThat(storageRoot.resolve(
                    "objects/" + firstResult.documentReference() + ".bin"
            )).exists();
            assertThat(storageRoot.resolve(
                    "objects/" + secondResult.documentReference() + ".bin"
            )).exists();
            assertThat(storageRoot.resolve("tmp")).isEmptyDirectory();
            assertThat(journalService.listAll())
                    .hasSize(2)
                    .allSatisfy(entry -> {
                        assertThat(entry.callName()).isEqualTo("DMS_UPLOAD");
                        assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
                    });

        } finally {
            executor.shutdownNow();
        }
    }

    private DmsStorageService service(
            DmsDocumentReferenceGenerator referenceGenerator
    ) {
        return new DmsStorageService(
                new FileSystemDmsBinaryStorage(storageRoot),
                outcomeWriter,
                referenceGenerator,
                Clock.fixed(STORED_AT, ZoneOffset.UTC)
        );
    }

    private static DmsStoreCommand validCommand() {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        return new DmsStoreCommand(
                CORRELATION_ID,
                "CIF000001",
                DmsDocumentType.INCOME_PROOF,
                "income.pdf",
                "application/pdf",
                content.length,
                () -> new ByteArrayInputStream(content)
        );
    }

    private static DmsObjectMetadata existingMetadataWithConflictingStorageKey() {
        return new DmsObjectMetadata(
                EXISTING_REFERENCE,
                "CIF000099",
                DmsDocumentType.INCOME_PROOF,
                "existing.pdf",
                "application/pdf",
                5,
                HELLO_SHA256,
                "objects/" + REFERENCE + ".bin",
                STORED_AT
        );
    }
}
