package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA representation of one document relation owned by a loan application.
 *
 * <p>The entity stores metadata only. Its generated ID is private persistence
 * detail; {@code documentId} is the opaque reference understood by the DMS
 * boundary. No document content is stored here.</p>
 */
@Entity
@Table(name = "loan_document_reference")
class LoanDocumentReferenceEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "loan_application_id", nullable = false, updatable = false)
    private LoanApplicationEntity loanApplication;

    @Column(name = "document_id", nullable = false, length = 64, updatable = false)
    private String documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 40, updatable = false)
    private LoanDocumentType documentType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LoanDocumentReferenceEntity() {
        // Required by JPA.
    }

    private LoanDocumentReferenceEntity(
            UUID id,
            LoanApplicationEntity loanApplication,
            LoanDocumentReferenceData data) {
        this.id = id;
        this.loanApplication = loanApplication;
        documentId = data.documentId();
        documentType = data.documentType();
        createdAt = data.createdAt();
    }

    /**
     * Creates one immutable relation owned by the supplied application entity.
     *
     * @param id private persistence ID
     * @param loanApplication owning application
     * @param data validated document reference data
     * @return new relation entity ready to persist
     */
    static LoanDocumentReferenceEntity create(
            UUID id,
            LoanApplicationEntity loanApplication,
            LoanDocumentReferenceData data) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (loanApplication == null) {
            throw new IllegalArgumentException("loanApplication must not be null");
        }
        if (data == null) {
            throw new IllegalArgumentException("data must not be null");
        }
        return new LoanDocumentReferenceEntity(id, loanApplication, data);
    }

    /**
     * Maps persistence fields without exposing the private relation ID.
     *
     * @return application-facing document reference
     */
    LoanDocumentReferenceData toData() {
        return new LoanDocumentReferenceData(documentId, documentType, createdAt);
    }
}

