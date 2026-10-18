/**
 * Implements required security audit recording inside the Saga.
 *
 * <p>The recording service builds canonical events and delegates exactly one
 * append to a separate short transaction. This package must depend only on
 * audit contracts and shared foundation abstractions, not on concrete JPA
 * persistence classes.</p>
 */
package com.digitalbank.lending.saga.audit.internal;
