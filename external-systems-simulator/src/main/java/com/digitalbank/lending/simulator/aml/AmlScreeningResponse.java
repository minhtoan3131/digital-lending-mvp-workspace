package com.digitalbank.lending.simulator.aml;

/**
 * Provider-owned AML response. It does not expose a lending application state.
 */
public record AmlScreeningResponse(
        String screeningCaseId,
        ScreeningStatus screeningStatus,
        MatchGrade matchGrade
) {

    static AmlScreeningResponse clear(AmlScreeningRequest request) {
        return response(request, MatchGrade.NO_MATERIAL_MATCH);
    }

    static AmlScreeningResponse hardHit(AmlScreeningRequest request) {
        return response(request, MatchGrade.HARD_HIT);
    }

    private static AmlScreeningResponse response(
            AmlScreeningRequest request,
            MatchGrade matchGrade
    ) {
        return new AmlScreeningResponse(
                "AML-" + request.screeningRequestId(),
                ScreeningStatus.COMPLETED,
                matchGrade
        );
    }

    public enum ScreeningStatus {
        COMPLETED
    }

    public enum MatchGrade {
        NO_MATERIAL_MATCH,
        HARD_HIT
    }
}

