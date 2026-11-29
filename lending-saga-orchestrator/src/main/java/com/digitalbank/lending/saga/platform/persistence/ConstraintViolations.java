package com.digitalbank.lending.saga.platform.persistence;

import org.hibernate.exception.ConstraintViolationException;

/**
 * Finds out which database constraint caused an error.
 */
public final class ConstraintViolations {

    private ConstraintViolations() {
    }

    /**
     * Returns true when the exception or one of its causes is a Hibernate constraint violation
     * with exactly this constraint name.
     */
    public static boolean hasConstraint(Throwable exception, String constraintName) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation
                    && constraintName.equals(violation.getConstraintName())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
