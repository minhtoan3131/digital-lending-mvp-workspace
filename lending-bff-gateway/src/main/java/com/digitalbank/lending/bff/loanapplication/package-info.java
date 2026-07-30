/**
 * Provides the BFF boundary for customer loan applications.
 *
 * <p>The feature owns the public HTTP contract, verified customer-context
 * mapping, application use cases, and the adapter that calls Saga. It does not
 * own loan application persistence or durable idempotency state.</p>
 */
package com.digitalbank.lending.bff.loanapplication;