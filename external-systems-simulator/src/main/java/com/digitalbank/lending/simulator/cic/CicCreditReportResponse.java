package com.digitalbank.lending.simulator.cic;

/**
 * CIC provider response. It has no Saga application status.
 */
public record CicCreditReportResponse(
        String creditReportId,
        ReportStatus reportStatus,
        CreditAssessment creditAssessment
) {

    static CicCreditReportResponse eligible(CicCreditReportRequest request) {
        return new CicCreditReportResponse(
                "CIC-" + request.inquiryRequestId(),
                ReportStatus.AVAILABLE,
                CreditAssessment.ELIGIBLE
        );
    }

    public enum ReportStatus {
        AVAILABLE
    }

    public enum CreditAssessment {
        ELIGIBLE
    }
}

