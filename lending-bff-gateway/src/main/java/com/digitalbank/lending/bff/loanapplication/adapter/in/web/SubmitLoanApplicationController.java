package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationUseCase;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provides the public API for submitting customer loan applications.
 *
 * <p>Spring Security verifies the Customer JWT before this controller runs.
 * The controller derives customer identity from that verified token, validates
 * the public request, and delegates submission to the application use case.</p>
 *
 * <p>The controller does not call Saga directly and does not create or store
 * application state.</p>
 */
@RestController
public final class SubmitLoanApplicationController {

    static final String PATH = "/api/v1/loan-applications";
    static final String IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key";
    static final String IDEMPOTENCY_REPLAYED_HEADER =
            "X-Idempotency-Replayed";

    private final CustomerRequestContextFactory contextFactory;
    private final SubmitLoanApplicationRequestMapper requestMapper;
    private final SubmitLoanApplicationUseCase useCase;

    public SubmitLoanApplicationController(
            CustomerRequestContextFactory contextFactory,
            SubmitLoanApplicationRequestMapper requestMapper,
            SubmitLoanApplicationUseCase useCase) {
        this.contextFactory = contextFactory;
        this.requestMapper = requestMapper;
        this.useCase = useCase;
    }

    /**
     * Accepts one new or safely replayed loan application submission.
     *
     * @param rawIdempotencyKey required canonical UUID v4
     * @param request strict public business request
     * @param authentication verified Customer JWT authentication
     * @param httpRequest current request with correlation metadata
     * @return HTTP 202 with Location, replay marker, and public acceptance
     */
    @PostMapping(
            path = PATH,
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SubmitLoanApplicationResponse> submit(
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) String rawIdempotencyKey,
            @Valid @RequestBody SubmitLoanApplicationRequest request,
            JwtAuthenticationToken authentication,
            HttpServletRequest httpRequest) {
        RequestContext context = contextFactory.create(
                authentication,
                httpRequest
        );
        SubmitLoanApplicationCommand command = requestMapper.toCommand(
                context,
                rawIdempotencyKey,
                request
        );
        SubmitLoanApplicationResult result = useCase.submit(command);

        URI location = URI.create(PATH + "/" + result.loanApplicationId());
        SubmitLoanApplicationResponse response =
                SubmitLoanApplicationResponse.from(
                        result,
                        context.correlationId()
                );

        return ResponseEntity.accepted()
                .location(location)
                .header(
                        IDEMPOTENCY_REPLAYED_HEADER,
                        Boolean.toString(result.idempotencyReplayed())
                )
                .body(response);
    }
}
