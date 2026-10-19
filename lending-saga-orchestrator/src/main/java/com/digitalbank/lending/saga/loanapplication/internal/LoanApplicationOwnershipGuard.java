package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;

/**
 * Compares trusted customer identity with one canonical loan application.
 *
 * <p>Ownership requires both the customer subject and CIF code to match.
 * The guard does not log values, load data, create HTTP errors, or write
 * security audit events.</p>
 */
final class LoanApplicationOwnershipGuard {

    private LoanApplicationOwnershipGuard() {
    }

    /**
     * Returns whether both trusted ownership values match the stored application.
     *
     * @param application canonical application loaded by its requested ID
     * @param customerSubject trusted customer subject
     * @param cifCode trusted customer CIF code
     * @return true only when both ownership values match
     */
    static boolean isOwnedBy(
            LoanApplicationData application,
            String customerSubject,
            String cifCode) {
        if (application == null) {
            throw new IllegalArgumentException("application must not be null");
        }
        if (customerSubject == null || cifCode == null) {
            throw new IllegalArgumentException(
                    "customerSubject and cifCode must not be null");
        }
        return application.customerSubject().equals(customerSubject)
                && application.cifCode().equals(cifCode);
    }
}
