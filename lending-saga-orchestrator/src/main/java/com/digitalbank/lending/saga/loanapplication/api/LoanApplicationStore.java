package com.digitalbank.lending.saga.loanapplication.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Persists and reads canonical loan application data.
 *
 * <p>The store exposes no delete operation because loan applications and
 * their document relations are durable business evidence.</p>
 *
 * <p>Implementations must persist an application and its document references
 * in the caller's transaction. Persistence failures must be propagated so the
 * outer submit transaction can roll back all state.</p>
 */
public interface LoanApplicationStore {

    /**
     * Inserts one new loan application and its document references.
     *
     * <p>The application and every document relation are one persistence unit.
     * The method joins an existing transaction when W2 opens one.</p>
     *
     * @param application validated application data with version zero
     * @return data read from the persisted entity
     */
    LoanApplicationData insert(LoanApplicationData application);

    /**
     * Finds one application with its document references.
     *
     * @param loanApplicationId application ID
     * @return stored application, or empty when it does not exist
     */
    Optional<LoanApplicationData> findById(UUID loanApplicationId);

    /**
     * Finds an application only when both trusted ownership values match.
     *
     * <p>An empty result means either the application does not exist or the
     * trusted customer context does not own it. Callers must not distinguish
     * these cases in an external response.</p>
     *
     * @param loanApplicationId application ID
     * @param customerSubject trusted subject from the verified customer context
     * @param cifCode trusted CIF code from the verified customer context
     * @return matched application, or empty for every ownership mismatch
     */
    Optional<LoanApplicationData> findOwnedById(
            UUID loanApplicationId,
            String customerSubject,
            String cifCode);


    /**
     * Counts stored loan applications.
     *
     * @return row count
     */
    long count();

    /**
     * Applies a terminal decision only to the expected PENDING_EVALUATION version.
     *
     * @param command the command containing decision details and version guard
     * @return the updated loan application data
     * @throws StaleLoanApplicationDecisionException if the optimistic version or state guard fails
     */
    LoanApplicationData applyUnderwritingDecision(ApplyUnderwritingDecisionCommand command);


    /**
     * Applies a contract signature only when every persistence guard matches.
     *
     * <p>A {@code false} result does not classify the reason. The application
     * service must reload through {@link #findOwnedById(UUID, String, String)}
     * and decide whether the result is a replay, state conflict, ownership miss,
     * or concurrent update conflict.</p>
     *
     * @param command validated signature values without OTP data
     * @return {@code true} when one row was updated; {@code false} when no row matched
     */
    boolean applyContractSignature(ApplyContractSignatureCommand command);

}
