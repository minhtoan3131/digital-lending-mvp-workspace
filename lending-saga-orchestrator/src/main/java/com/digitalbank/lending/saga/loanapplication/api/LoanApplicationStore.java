package com.digitalbank.lending.saga.loanapplication.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Persists and reads canonical loan application data.
 *
 * <p>It has no delete operation because applications are durable business evidence. Persistence
 * failures must be passed up so the outer transaction can roll back.</p>
 */
public interface LoanApplicationStore {

    /**
     * Inserts one application and its document references as one unit. It joins an existing
     * transaction.
     */
    LoanApplicationData insert(LoanApplicationData application);

    Optional<LoanApplicationData> findById(UUID loanApplicationId);

    /**
     * Finds an application only when both ownership values match.
     *
     * <p>An empty result means missing or not owned. Callers must not tell these apart in an
     * external
     * response.</p>
     */
    Optional<LoanApplicationData> findOwnedById(
            UUID loanApplicationId,
            String customerSubject,
            String cifCode);


    long count();

    /**
     * Applies a final decision only to the expected PENDING_EVALUATION version.
     *
     * @throws StaleLoanApplicationDecisionException if the version or state guard fails
     */
    LoanApplicationData applyUnderwritingDecision(ApplyUnderwritingDecisionCommand command);


    /**
     * Applies a contract signature only when every persistence guard matches.
     *
     * <p>{@code false} does not say why. The service must reload with
     * {@link #findOwnedById(UUID, String, String)} and decide if it is a replay, state conflict,
     * ownership miss or concurrent update.</p>
     */
    boolean applyContractSignature(ApplyContractSignatureCommand command);

    /**
     * Moves an APPROVED and signed application to DISBURSING, only if its version is still the
     * expected one.
     *
     * <p>{@code false} means no row changed. It does not say why. The caller treats it as a
     * concurrent change and rolls back its own transaction.</p>
     */
    boolean startDisbursement(StartDisbursementCommand command);

    /**
     * Moves a DISBURSING application to DISBURSEMENT_FAILED, only if its version is still the
     * expected one.
     *
     * <p>{@code false} means no row changed. It does not say why. The caller treats it as a
     * concurrent change and rolls back its own transaction.</p>
     */
    boolean failDisbursement(FailDisbursementCommand command);

    /**
     * Moves a DISBURSING application to DISBURSED, only if its version is still the expected one.
     *
     * <p>{@code false} means no row changed. It does not say why. The caller treats it as a
     * concurrent change and rolls back its own transaction.</p>
     */
    boolean completeDisbursement(CompleteDisbursementCommand command);

}
