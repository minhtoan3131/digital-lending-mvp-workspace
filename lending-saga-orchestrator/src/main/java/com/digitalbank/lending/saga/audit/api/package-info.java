/**
 * Defines persistence-independent security audit contracts owned by the Saga.
 *
 * <p>Types in this package describe canonical security events, the required
 * recording use case, and the append-only storage need. They must not depend
 * on Spring Web, JPA, Hibernate, or concrete persistence classes.</p>
 */
package com.digitalbank.lending.saga.audit.api;
