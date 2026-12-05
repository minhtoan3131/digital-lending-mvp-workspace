package com.digitalbank.lending.saga.disbursement.domain;

/**
 * Why a disbursement transaction ended in FAILED.
 */
public enum DisbursementFailureReason {
    FEE_COLLECTION_DEFINITIVE_FAILURE,
    CORE_REJECTED_FEE_REFUNDED
}
