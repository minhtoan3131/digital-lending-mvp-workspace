package com.digitalbank.lending.saga.loanapplication.api;

/**
 * Checks if a customer owns a loan application: the subject and the CIF code must both match.
 * The caller decides what to do for a missing or foreign application.
 */
public final class LoanApplicationOwnershipGuard {

    private LoanApplicationOwnershipGuard() {
    }

    public static boolean isOwnedBy(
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
