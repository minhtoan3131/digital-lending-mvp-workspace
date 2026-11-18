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
 * The public API to submit a loan application. It takes the customer identity from the verified
 * token, validates the request and calls the use case. It never calls Saga directly and keeps no
 * application state.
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
     * Accepts one new or safely replayed submission. Returns HTTP 202 with {@code Location} and the
     * replay marker.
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
