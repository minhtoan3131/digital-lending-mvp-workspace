package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the BFF-only endpoint that confirms a disbursement.
 *
 * <p>Security lets only the BFF service token reach this class. The controller maps transport data
 * and calls the use case. The use case decides everything else. The correlation filter owns the
 * response header, so this class does not add another one.</p>
 */
@RestController
@RequestMapping("/internal/v1/loan-applications")
final class InternalDisbursementController {

    static final String CUSTOMER_SUBJECT_HEADER = "X-Customer-Subject";
    static final String CUSTOMER_CIF_HEADER = "X-Customer-Cif-Code";
    static final String IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key";
    static final String IDEMPOTENCY_REPLAYED_HEADER = "X-Idempotency-Replayed";

    private final ConfirmDisbursementUseCase confirmDisbursementUseCase;
    private final InternalConfirmDisbursementRequestMapper requestMapper;

    InternalDisbursementController(
            ConfirmDisbursementUseCase confirmDisbursementUseCase,
            InternalConfirmDisbursementRequestMapper requestMapper) {
        this.confirmDisbursementUseCase = confirmDisbursementUseCase;
        this.requestMapper = requestMapper;
    }

    /**
     * Accepts one new or replayed confirmation. Both return HTTP 202.
     */
    @PostMapping(
            value = "/{loanApplicationId}/disbursements",
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<InternalConfirmDisbursementResponse> confirm(
            @PathVariable("loanApplicationId") String loanApplicationId,
            @RequestHeader(CUSTOMER_SUBJECT_HEADER) String customerSubject,
            @RequestHeader(CUSTOMER_CIF_HEADER) String cifCode,
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) String idempotencyKey,
            @RequestHeader(CorrelationContext.HEADER_NAME) String correlationId,
            @Valid @RequestBody InternalConfirmDisbursementRequest request) {
        ConfirmDisbursementCommand command = requestMapper.toCommand(
                loanApplicationId, customerSubject, cifCode, idempotencyKey, correlationId, request);

        ConfirmDisbursementResult result = confirmDisbursementUseCase.confirm(command);

        return ResponseEntity.accepted()
                .header(IDEMPOTENCY_REPLAYED_HEADER, Boolean.toString(result.replayed()))
                .body(InternalConfirmDisbursementResponse.from(result, command.correlationId()));
    }
}
