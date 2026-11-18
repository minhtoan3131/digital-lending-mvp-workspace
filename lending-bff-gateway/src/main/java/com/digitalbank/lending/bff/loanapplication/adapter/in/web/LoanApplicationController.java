package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationUseCase;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractResult;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractUseCase;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import com.digitalbank.lending.bff.platform.security.LoanApplicationPublicRoutes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public endpoints to read an application and to sign its contract. Security checks the customer
 * token
 * and the scope before these methods run. Saga owns ownership, state, OTP check and same-version
 * replay.
 * The controller does no preliminary read and no automatic signing retry.
 */
@RestController
public final class LoanApplicationController {

    private final CustomerRequestContextFactory contextFactory;
    private final LoanApplicationRequestMapper requestMapper;
    private final GetLoanApplicationUseCase getUseCase;
    private final SignLoanContractUseCase signUseCase;
    private final Clock clock;

    public LoanApplicationController(
            CustomerRequestContextFactory contextFactory,
            LoanApplicationRequestMapper requestMapper,
            GetLoanApplicationUseCase getUseCase,
            SignLoanContractUseCase signUseCase,
            Clock clock) {
        this.contextFactory = contextFactory;
        this.requestMapper = requestMapper;
        this.getUseCase = getUseCase;
        this.signUseCase = signUseCase;
        this.clock = clock;
    }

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

    /**
     * The request has a transient OTP and must not be logged. A transport failure must not cause a
     * second
     * signing attempt from this method.
     */
    @PostMapping(path = LoanApplicationPublicRoutes.SIGN_PATH,
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public SignLoanContractResponse sign(
            @PathVariable("loanApplicationId") String rawApplicationId,
            @Valid @RequestBody SignLoanContractRequest request,
            JwtAuthenticationToken authentication,
            HttpServletRequest httpRequest) {
        RequestContext context = contextFactory.create(authentication, httpRequest);
        SignLoanContractResult result = signUseCase.sign(
                requestMapper.toCommand(context, rawApplicationId, request));
        return SignLoanContractResponse.from(result, context.correlationId(), Instant.now(clock));
    }
}
