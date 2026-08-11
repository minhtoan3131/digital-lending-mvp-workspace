package com.digitalbank.lending.simulator.cic;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the provider-facing CIC credit report endpoint.
 */
@RestController
public final class CicCreditReportController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";

    private final CicCreditReportFixtureService fixtureService;

    public CicCreditReportController(CicCreditReportFixtureService fixtureService) {
        this.fixtureService = fixtureService;
    }

    @PostMapping(
            path = "/simulator/v1/cic/credit-reports",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<CicCreditReportResponse> createReport(
            @RequestBody CicCreditReportRequest request,
            @RequestHeader(CORRELATION_HEADER) String rawCorrelationId
    ) {
        UUID correlationId =
                UnderwritingProviderRequestValidator.requireCorrelationId(rawCorrelationId);
        return ResponseEntity.ok(fixtureService.createReport(request, correlationId));
    }
}

