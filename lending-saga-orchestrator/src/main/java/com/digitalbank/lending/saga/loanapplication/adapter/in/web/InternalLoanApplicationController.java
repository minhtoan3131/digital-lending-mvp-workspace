package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes owned read and contract signing to the trusted BFF service.
 *
 * <p>Security authorizes the caller before these methods run. The mapper
 * validates transport input, and the existing use cases enforce ownership,
 * state, OTP, replay, and transaction rules. This controller does not access
 * a repository or log request data.</p>
 */
@RestController
@RequestMapping("/internal/v1/loan-applications")
final class InternalLoanApplicationController {

    static final String CUSTOMER_SUBJECT_HEADER = "X-Customer-Subject";
    static final String CUSTOMER_CIF_HEADER = "X-Customer-Cif-Code";

    private final GetLoanApplicationUseCase getUseCase;
    private final SignLoanContractUseCase signUseCase;
    private final InternalLoanApplicationRequestMapper requestMapper;

    InternalLoanApplicationController(
            GetLoanApplicationUseCase getUseCase,
            SignLoanContractUseCase signUseCase,
            InternalLoanApplicationRequestMapper requestMapper) {
        this.getUseCase = getUseCase;
        this.signUseCase = signUseCase;
        this.requestMapper = requestMapper;
    }

    /**
     * Reads one owned application without changing its state.
     */
    @GetMapping(value = "/{loanApplicationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<InternalLoanApplicationResponse> get(
            @PathVariable("loanApplicationId") String loanApplicationId,
            @RequestHeader(CUSTOMER_SUBJECT_HEADER) String customerSubject,
            @RequestHeader(CUSTOMER_CIF_HEADER) String cifCode,
            @RequestHeader(CorrelationContext.HEADER_NAME) String correlationId) {
        var query = requestMapper.toQuery(
                loanApplicationId, customerSubject, cifCode, correlationId);
        var response = InternalLoanApplicationResponse.from(getUseCase.get(query));
        return ResponseEntity.ok()
                .header(CorrelationContext.HEADER_NAME, query.correlationId().toString())
                .body(response);
    }

    /**
     * Signs or replays one exact contract version through the existing use case.
     *
     * <p>Both first signing and same-version replay return HTTP 200. The
     * returned signing time is the persisted time provided by the use case.</p>
     */
    @PostMapping(
            value = "/{loanApplicationId}/contract-signatures",
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<InternalContractSignatureResponse> sign(
            @PathVariable("loanApplicationId") String loanApplicationId,
            @RequestHeader(CUSTOMER_SUBJECT_HEADER) String customerSubject,
            @RequestHeader(CUSTOMER_CIF_HEADER) String cifCode,
            @RequestHeader(CorrelationContext.HEADER_NAME) String correlationId,
            @Valid @RequestBody InternalContractSignatureRequest request) {
        var command = requestMapper.toCommand(
                loanApplicationId, customerSubject, cifCode, correlationId, request);
        var response = InternalContractSignatureResponse.from(signUseCase.sign(command));
        return ResponseEntity.ok()
                .header(CorrelationContext.HEADER_NAME, command.correlationId().toString())
                .body(response);
    }
}
