package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the BFF-only internal submit application endpoint.
 *
 * <p>Spring Security authorizes the BFF service token before this controller
 * receives trusted customer headers. The controller maps transport data and
 * delegates all business and idempotency behavior to the W2 use case.</p>
 */
@RestController
@RequestMapping("/internal/v1/loan-applications")
final class InternalSubmitApplicationController {

    static final String IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key";
    static final String CUSTOMER_SUBJECT_HEADER = "X-Customer-Subject";
    static final String CUSTOMER_CIF_HEADER = "X-Customer-Cif-Code";
    static final String IDEMPOTENCY_REPLAYED_HEADER = "X-Idempotency-Replayed";

    private final SubmitApplicationUseCase submitApplicationUseCase;
    private final InternalSubmitApplicationRequestMapper requestMapper;

    InternalSubmitApplicationController(
            SubmitApplicationUseCase submitApplicationUseCase,
            InternalSubmitApplicationRequestMapper requestMapper) {
        this.submitApplicationUseCase = submitApplicationUseCase;
        this.requestMapper = requestMapper;
    }

    /**
     * Accepts one new or replayed submit application command.
     *
     * @param customerSubject trusted customer subject
     * @param cifCode trusted customer CIF code
     * @param idempotencyKey client idempotency key propagated by BFF
     * @param correlationId current correlation ID propagated by BFF
     * @param request strict business request body
     * @return HTTP 202 with canonical internal acceptance
     */
    @PostMapping(
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<InternalSubmitApplicationResponse> submit(
            @RequestHeader(CUSTOMER_SUBJECT_HEADER) String customerSubject,
            @RequestHeader(CUSTOMER_CIF_HEADER) String cifCode,
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) String idempotencyKey,
            @RequestHeader(CorrelationContext.HEADER_NAME) String correlationId,
            @Valid @RequestBody InternalSubmitApplicationRequest request) {
        SubmitApplicationResult result = submitApplicationUseCase.submit(
                requestMapper.toCommand(
                        customerSubject, cifCode, idempotencyKey, correlationId, request));

        InternalSubmitApplicationResponse response = InternalSubmitApplicationResponse.from(result);

        return ResponseEntity.accepted()
                .header(IDEMPOTENCY_REPLAYED_HEADER, Boolean.toString(result.replayed()))
                .body(response);
    }
}

