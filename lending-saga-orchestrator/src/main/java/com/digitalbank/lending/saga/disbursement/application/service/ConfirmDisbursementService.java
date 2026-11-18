package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventCommand;
import com.digitalbank.lending.saga.audit.api.RecordSecurityAuditEventUseCase;
import com.digitalbank.lending.saga.audit.api.SecurityAuditAction;
import com.digitalbank.lending.saga.audit.api.SecurityAuditEventType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditOutcome;
import com.digitalbank.lending.saga.audit.api.SecurityAuditPrincipalType;
import com.digitalbank.lending.saga.audit.api.SecurityAuditReasonCode;
import com.digitalbank.lending.saga.audit.api.SecurityAuditResourceType;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementConfirmationInvalidException;
import com.digitalbank.lending.saga.disbursement.application.port.out.DuplicateDisbursementTransactionException;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementConfirmationDecision;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementConfirmationGuard;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.idempotency.api.DuplicateLogicalIdempotencyRecordException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationOwnershipGuard;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs one disbursement confirmation: key, owner, rules, then one transaction.
 *
 * <p>The caller must start outside a transaction. A rejection that needs an audit event commits
 * the event before the exception is thrown. The service has no transaction of its own. It makes
 * no call to the fee system or Core.</p>
 */
@Component
final class ConfirmDisbursementService implements ConfirmDisbursementUseCase {

    private final IdempotencyRecordStore idempotencyRecordStore;
    private final LoanApplicationStore loanApplicationStore;
    private final RecordSecurityAuditEventUseCase auditUseCase;
    private final DisbursementTransactionFactory transactionFactory;
    private final ConfirmDisbursementIdempotencyResolver resolver;
    private final ConfirmDisbursementTransaction transaction;
    private final Clock clock;

    ConfirmDisbursementService(
            IdempotencyRecordStore idempotencyRecordStore,
            LoanApplicationStore loanApplicationStore,
            RecordSecurityAuditEventUseCase auditUseCase,
            DisbursementTransactionFactory transactionFactory,
            ConfirmDisbursementIdempotencyResolver resolver,
            ConfirmDisbursementTransaction transaction,
            Clock clock) {
        this.idempotencyRecordStore = idempotencyRecordStore;
        this.loanApplicationStore = loanApplicationStore;
        this.auditUseCase = auditUseCase;
        this.transactionFactory = transactionFactory;
        this.resolver = resolver;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Disbursement confirmation must start outside a transaction");
        }

        ConfirmDisbursementFingerprint fingerprint = ConfirmDisbursementFingerprint.from(command);
        LogicalIdempotencyKey logicalKey = new LogicalIdempotencyKey(
                command.customerSubject(),
                IdempotencyOperationType.CONFIRM_DISBURSEMENT,
                command.idempotencyKey());

        // The key check goes first. After a success the application is already DISBURSING, so a
        // valid retry would fail the state rule if it ran before this check.
        Optional<IdempotencyRecordData> existing = idempotencyRecordStore.find(logicalKey);
        if (existing.isPresent()) {
            return resolver.resolve(existing.get(), fingerprint);
        }

        LoanApplicationData application = loanApplicationStore
                .findById(command.loanApplicationId())
                .orElseThrow(LoanApplicationNotFoundException::new);
        requireOwner(command, application);
        requireAllowed(command, application);

        Instant acceptedAt = clock.instant();
        DisbursementTransaction ticket = transactionFactory.create(
                application.loanApplicationId(), command.correlationId(), acceptedAt);
        try {
            return transaction.execute(
                    logicalKey, fingerprint, application.version(), ticket, acceptedAt);
        } catch (DuplicateLogicalIdempotencyRecordException exception) {
            // Another request with the same key won. The transaction is already rolled back.
            IdempotencyRecordData winner = idempotencyRecordStore.find(logicalKey)
                    .orElseThrow(() -> new IdempotencyReplayUnavailableException(
                            "The winning idempotency record could not be loaded", exception));
            return resolver.resolve(winner, fingerprint);
        } catch (DuplicateDisbursementTransactionException exception) {
            // A request with another key won. This is a normal race, so it has no audit event.
            throw new ApplicationStateConflictException();
        }
    }

    // The owner check goes before the rules, so a stranger cannot learn the state or the amount.
    private void requireOwner(ConfirmDisbursementCommand command, LoanApplicationData application) {
        boolean owned = LoanApplicationOwnershipGuard.isOwnedBy(
                application, command.customerSubject(), command.cifCode());
        if (!owned) {
            recordRejection(
                    command,
                    SecurityAuditEventType.RESOURCE_OWNERSHIP_VIOLATION,
                    SecurityAuditReasonCode.OWNERSHIP_MISMATCH);
            throw new LoanApplicationNotFoundException();
        }
    }

    private void requireAllowed(ConfirmDisbursementCommand command, LoanApplicationData application) {
        DisbursementConfirmationDecision decision =
                DisbursementConfirmationGuard.evaluate(application, command.approvedAmount());
        switch (decision) {
            case ALLOWED -> { }
            case APPLICATION_NOT_APPROVED -> {
                recordRejection(
                        command,
                        SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                        SecurityAuditReasonCode.APPLICATION_NOT_APPROVED);
                throw new ApplicationStateConflictException();
            }
            case CONTRACT_NOT_SIGNED -> {
                recordRejection(
                        command,
                        SecurityAuditEventType.APPLICATION_STATE_GUARD_REJECTED,
                        SecurityAuditReasonCode.CONTRACT_NOT_SIGNED);
                throw new ApplicationStateConflictException();
            }
            case APPROVED_AMOUNT_MISMATCH -> {
                recordRejection(
                        command,
                        SecurityAuditEventType.APPROVED_AMOUNT_TAMPERING,
                        SecurityAuditReasonCode.APPROVED_AMOUNT_MISMATCH);
                throw new DisbursementConfirmationInvalidException();
            }
        }
    }

    private void recordRejection(
            ConfirmDisbursementCommand command,
            SecurityAuditEventType eventType,
            SecurityAuditReasonCode reasonCode) {
        auditUseCase.record(new RecordSecurityAuditEventCommand(
                eventType,
                SecurityAuditPrincipalType.CUSTOMER,
                command.customerSubject(),
                SecurityAuditAction.CONFIRM_DISBURSEMENT,
                SecurityAuditResourceType.LOAN_APPLICATION,
                command.loanApplicationId(),
                SecurityAuditOutcome.REJECTED,
                reasonCode,
                command.correlationId()));
    }
}
