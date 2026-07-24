package com.digitalbank.lending.simulator.platform.persistence.dms;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.dms.DmsDocumentType;
import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DmsObjectMetadataPersistenceIT extends AbstractSimulatorSpringBootIT {

    @Autowired
    private DmsObjectMetadataWriter writer;

    @Autowired
    private DmsObjectMetadataStore store;

    @Test
    void migration_ShouldCreateDmsObjectTable() {
        Integer tableCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = 'simulator_dms_object'
                """,
                Integer.class
        );

        assertThat(tableCount).isEqualTo(1);
    }

    @Test
    void writer_ShouldPersistAndReadMetadata() {
        DmsObjectMetadata expected = new DmsObjectMetadata(
                "DMS-OBJ-persistence-test",
                "CIF000001",
                DmsDocumentType.INCOME_PROOF,
                "income.pdf",
                "application/pdf",
                5,
                "2cf24dba5fb0a30e26e83b2ac5b9e29e"
                        + "1b161e5c1fa7425e73043362938b9824",
                "objects/DMS-OBJ-persistence-test.bin",
                Instant.parse("2026-07-17T00:00:00Z")
        );

        writer.write(expected);

        assertThat(store.findByReference(expected.documentReference()))
                .contains(expected);
        assertThat(store.count()).isEqualTo(1);
    }

    @Test
    void migration_ShouldBeRecordedByFlyway() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE script = 'V5__create_simulator_dms_object.sql'
                  AND success = true
                """,
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
    }
}
