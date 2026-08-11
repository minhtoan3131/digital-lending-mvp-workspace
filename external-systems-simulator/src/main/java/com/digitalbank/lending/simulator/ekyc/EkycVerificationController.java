package com.digitalbank.lending.simulator.ekyc;

import com.digitalbank.lending.simulator.underwriting.adapter.in.web.UnderwritingProviderRequestValidator;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the provider-facing eKYC verification endpoint.
 */
@RestController
public final class EkycVerificationController {

    private static final String CORRELATION_HEADER = "X-Correlation-ID";

    private final EkycVerificationFixtureService fixtureService;

    public EkycVerificationController(EkycVerificationFixtureService fixtureService) {
        this.fixtureService = fixtureService;
    }

    @PostMapping(
            path = "/simulator/v1/ekyc/verification-cases",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<EkycVerificationResponse> verify(
            @RequestBody EkycVerificationRequest request,
            @RequestHeader(CORRELATION_HEADER) String rawCorrelationId
    ) {
        UUID correlationId =
                UnderwritingProviderRequestValidator.requireCorrelationId(rawCorrelationId);
        return ResponseEntity.ok(fixtureService.verify(request, correlationId));
    }
}
