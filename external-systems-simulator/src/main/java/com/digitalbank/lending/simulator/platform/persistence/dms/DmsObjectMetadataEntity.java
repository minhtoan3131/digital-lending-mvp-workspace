package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsDocumentType;
import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "simulator_dms_object")
class DmsObjectMetadataEntity {

    @Id
    @Column(name = "document_reference", nullable = false, length = 64)
    private String documentReference;

    @Column(name = "owner_customer_no", nullable = false, length = 64)
    private String ownerCustomerNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 32)
    private DmsDocumentType documentType;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "checksum_sha256", nullable = false, length = 64)
    private String checksumSha256;

    @Column(name = "storage_key", nullable = false, unique = true, length = 128)
    private String storageKey;

    @Column(name = "stored_at", nullable = false)
    private Instant storedAt;

    protected DmsObjectMetadataEntity() {
    }

    private DmsObjectMetadataEntity(DmsObjectMetadata metadata) {
        this.documentReference = metadata.documentReference();
        this.ownerCustomerNo = metadata.ownerCustomerNo();
        this.documentType = metadata.documentType();
        this.originalFileName = metadata.originalFileName();
        this.contentType = metadata.contentType();
        this.sizeBytes = metadata.sizeBytes();
        this.checksumSha256 = metadata.checksumSha256();
        this.storageKey = metadata.storageKey();
        this.storedAt = metadata.storedAt();
    }

    static DmsObjectMetadataEntity from(DmsObjectMetadata metadata) {
        return new DmsObjectMetadataEntity(metadata);
    }

    DmsObjectMetadata toMetadata() {
        return new DmsObjectMetadata(
                documentReference,
                ownerCustomerNo,
                documentType,
                originalFileName,
                contentType,
                sizeBytes,
                checksumSha256,
                storageKey,
                storedAt
        );
    }
}
