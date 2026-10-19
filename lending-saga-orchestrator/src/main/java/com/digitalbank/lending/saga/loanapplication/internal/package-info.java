/**
 * Implements loan application behavior behind the public application boundary.
 *
 * <p>The package owns submit normalization, stable replay, owned reads,
 * guarded contract signing, and security-sensitive rejection classification.
 * Required audit recording is requested through {@code audit.api}; concrete
 * audit persistence remains outside this package.</p>
 *
 * <p>Transport adapters must use {@code loanapplication.api} and must not
 * depend on these internal classes.</p>
 */
package com.digitalbank.lending.saga.loanapplication.internal;
