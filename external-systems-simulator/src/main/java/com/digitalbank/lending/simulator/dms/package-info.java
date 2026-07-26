/**
 * Implements the Simulator DMS provider contract and document storage workflow.
 *
 * <p>This package owns provider request validation, canonical DMS models,
 * storage orchestration, provider responses, and safe error mapping. Filesystem
 * and database mechanics remain under the platform packages.</p>
 *
 * <p>Document content is passed as a stream. It must not be materialized as a
 * complete byte array or written to logs and journal entries.</p>
 */
package com.digitalbank.lending.simulator.dms;
