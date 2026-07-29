/**
 * Implements loan application behavior behind the public application boundary.
 *
 * <p>The package owns submit normalization, initial-state creation, request
 * fingerprinting, stable replay, and the local transaction. Transport adapters
 * must use {@code loanapplication.api} and must not depend on these classes.</p>
 */
package com.digitalbank.lending.saga.loanapplication.internal;

