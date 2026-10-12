package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationUseCase;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import com.digitalbank.lending.bff.platform.security.LoanApplicationPublicRoutes;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes customer application operations through the public BFF contract.
 *
 * <p>Security checks the customer token and scope before these methods run.
 * The controller maps trusted context and public data to application input.
 * Saga remains responsible for ownership, state, and contract decisions.</p>
 */
@RestController
public final class LoanApplicationController {

    private final CustomerRequestContextFactory contextFactory;
    private final LoanApplicationRequestMapper requestMapper;
    private final GetLoanApplicationUseCase getUseCase;
    private final Clock clock;

    public LoanApplicationController(
            CustomerRequestContextFactory contextFactory,
            LoanApplicationRequestMapper requestMapper,
            GetLoanApplicationUseCase getUseCase,
            Clock clock) {
        this.contextFactory = contextFactory;
        this.requestMapper = requestMapper;
        this.getUseCase = getUseCase;
        this.clock = clock;
    }

    /**
     * Reads one application using verified customer context.
     *
     * @param rawApplicationId canonical UUID v4 from the public path
     * @param authentication customer authentication already checked by security
     * @param httpRequest request carrying the resolved correlation attribute
     * @return the allowlisted view with fresh BFF response metadata
     */
    @GetMapping(path = LoanApplicationPublicRoutes.READ_PATH,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public GetLoanApplicationResponse get(
            @PathVariable("loanApplicationId") String rawApplicationId,
            JwtAuthenticationToken authentication,
            HttpServletRequest httpRequest) {
        RequestContext context = contextFactory.create(authentication, httpRequest);
        GetLoanApplicationResult result = getUseCase.get(
                requestMapper.toQuery(context, rawApplicationId));
        return GetLoanApplicationResponse.from(result, context.correlationId(), Instant.now(clock));
    }
}
