package com.digitalbank.lending.saga.platform.persistence.loanapplication;

import com.digitalbank.lending.saga.foundation.id.IdGenerator;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanDocumentReferenceData;
import com.digitalbank.lending.saga.platform.persistence.BaseJpaEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA form of a loan application. Business code uses {@link LoanApplicationData}.
 *
 * <p>Document relations are saved together with the application by cascade.</p>
 */
@Entity
@Table(name = "loan_application")
class LoanApplicationEntity extends BaseJpaEntity {

    @Column(name = "customer_subject", nullable = false, length = 128)
    private String customerSubject;

    @Column(name = "cif_code", nullable = false, length = 32)
    private String cifCode;

    @Column(name = "product_code", nullable = false, length = 64)
    private String productCode;

    @Column(name = "requested_amount", nullable = false)
    private Long requestedAmount;

    @Column(name = "approved_amount")
    private Long approvedAmount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "term_months", nullable = false)
    private Integer termMonths;

    @Column(name = "loan_purpose", nullable = false, length = 100)
    private String loanPurpose;

    @Column(name = "settlement_account_id", nullable = false, length = 64)
    private String settlementAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "application_status", nullable = false, length = 32)
    private LoanApplicationStatus applicationStatus;

    @Column(name = "contract_signed", nullable = false)
    private Boolean contractSigned;

    @Column(name = "contract_version", length = 64)
    private String contractVersion;

    @Column(name = "contract_signed_at")
    private Instant contractSignedAt;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @OneToMany(
            mappedBy = "loanApplication",
            cascade = {CascadeType.PERSIST, CascadeType.MERGE},
            fetch = FetchType.LAZY
    )
    @OrderBy("documentId ASC")
    private List<LoanDocumentReferenceEntity> documents = new ArrayList<>();

    protected LoanApplicationEntity() {
        // Required by JPA.
    }

    private LoanApplicationEntity(LoanApplicationData data, IdGenerator idGenerator) {
        super(data.loanApplicationId(), data.createdAt());
        if (data.version() != 0) {
            throw new IllegalArgumentException("New loan application version must be zero");
        }

        customerSubject = data.customerSubject();
        cifCode = data.cifCode();
        productCode = data.productCode();
        requestedAmount = data.requestedAmount();
        approvedAmount = data.approvedAmount();
        currency = data.currency();
        termMonths = data.termMonths();
        loanPurpose = data.loanPurpose();
        settlementAccountId = data.settlementAccountId();
        applicationStatus = data.applicationStatus();
        contractSigned = data.contractSigned();
        contractVersion = data.contractVersion();
        contractSignedAt = data.contractSignedAt();
        submittedAt = data.submittedAt();
        touch(data.updatedAt());

        for (LoanDocumentReferenceData document : data.documents()) {
            documents.add(
                    LoanDocumentReferenceEntity.create(
                            idGenerator.newId(),
                            this,
                            document
                    )
            );
        }
    }

    /**
     * A private ID is generated for each document relation. The public document ID stays the opaque
     * reference from the data model.
     */
    static LoanApplicationEntity create(LoanApplicationData data, IdGenerator idGenerator) {
        if (data == null) {
            throw new IllegalArgumentException("data must not be null");
        }
        if (idGenerator == null) {
            throw new IllegalArgumentException("idGenerator must not be null");
        }
        return new LoanApplicationEntity(data, idGenerator);
    }

    LoanApplicationData toData() {
        List<LoanDocumentReferenceData> documentData = documents.stream()
                .map(LoanDocumentReferenceEntity::toData)
                .toList();

        return new LoanApplicationData(
                id(),
                customerSubject,
                cifCode,
                productCode,
                requestedAmount,
                approvedAmount,
                currency,
                termMonths,
                loanPurpose,
                settlementAccountId,
                applicationStatus,
                contractSigned,
                contractVersion,
                contractSignedAt,
                submittedAt,
                version(),
                createdAt(),
                updatedAt(),
                documentData
        );
    }
}

