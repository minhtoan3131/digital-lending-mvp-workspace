package com.digitalbank.lending.simulator.aml;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the provider-facing AML screening endpoint.
 *
 * <p>Authentication, trusted Saga caller, and AML scope are enforced by the
 * security filter chain before this controller runs.</p>
 */
@RestController
public final class AmlScreeningController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";

    private final AmlScreeningFixtureService fixtureService;

    public AmlScreeningController(AmlScreeningFixtureService fixtureService) {
        this.fixtureService = fixtureService;
    }

    @PostMapping(
            path = "/simulator/v1/aml/screening-cases",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AmlScreeningResponse> screen(
            @RequestBody AmlScreeningRequest request,
            @RequestHeader(CORRELATION_HEADER) String rawCorrelationId
    ) {
        UUID correlationId =
                UnderwritingProviderRequestValidator.requireCorrelationId(rawCorrelationId);
        return ResponseEntity.ok(fixtureService.screen(request, correlationId));
    }
}

