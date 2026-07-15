/**
 * Provides the customer Dashboard feature.
 *
 * <p>The feature authenticates customer requests, reads CRM and Core Balance
 * data through application ports, and returns one client-facing response.
 * CRM profile failures use a safe greeting fallback.
 *
 * <p>The package follows an application-and-adapters structure. Application
 * code does not depend on provider HTTP clients or provider wire models.
 */
package com.digitalbank.lending.bff.dashboard;