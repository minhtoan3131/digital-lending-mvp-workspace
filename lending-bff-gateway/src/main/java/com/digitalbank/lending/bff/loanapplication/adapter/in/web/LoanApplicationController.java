package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementResult;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementUseCase;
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
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public endpoints to read an application, sign its contract and confirm its disbursement.
 * Security checks the customer token and the scope before these methods run. Saga owns
 * ownership, state, OTP check, amount check and same-key replay. The controller does no
 * preliminary read and no automatic retry.
 */
@RestController
public final class LoanApplicationController {

    private final CustomerRequestContextFactory contextFactory;
    private final LoanApplicationRequestMapper requestMapper;
    private final GetLoanApplicationUseCase getUseCase;
    private final SignLoanContractUseCase signUseCase;
    private final ConfirmDisbursementUseCase confirmUseCase;
    private final Clock clock;

    public LoanApplicationController(
            CustomerRequestContextFactory contextFactory,
            LoanApplicationRequestMapper requestMapper,
            GetLoanApplicationUseCase getUseCase,
            SignLoanContractUseCase signUseCase,
            ConfirmDisbursementUseCase confirmUseCase,
            Clock clock) {
        this.contextFactory = contextFactory;
        this.requestMapper = requestMapper;
        this.getUseCase = getUseCase;
        this.signUseCase = signUseCase;
        this.confirmUseCase = confirmUseCase;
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

    /**
     * Accepts one new or replayed confirmation and returns HTTP 202. A {@code 503} does not prove
     * that Saga saved nothing, so the app must send the same idempotency key again.
     */
    @PostMapping(path = LoanApplicationPublicRoutes.DISBURSEMENT_PATH,
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ConfirmDisbursementResponse> confirmDisbursement(
            @PathVariable("loanApplicationId") String rawApplicationId,
            @RequestHeader(SubmitLoanApplicationController.IDEMPOTENCY_KEY_HEADER)
            String rawIdempotencyKey,
            @Valid @RequestBody ConfirmDisbursementRequest request,
            JwtAuthenticationToken authentication,
            HttpServletRequest httpRequest) {
        RequestContext context = contextFactory.create(authentication, httpRequest);
        ConfirmDisbursementResult result = confirmUseCase.confirm(
                requestMapper.toConfirmDisbursementCommand(
                        context, rawApplicationId, rawIdempotencyKey, request));
        return ResponseEntity.accepted()
                .header(SubmitLoanApplicationController.IDEMPOTENCY_REPLAYED_HEADER,
                        Boolean.toString(result.idempotencyReplayed()))
                .body(ConfirmDisbursementResponse.from(result, context.correlationId()));
    }
}
