# Deferred confirm API

Scenario: SEC-002 and the confirm portion of SEC-003  
Current status: `DEFERRED_API_COMPLETION_TO_VS11`

## Reason

VS-07 provides the reusable confirmation decision policy only. It deliberately does not open a
partial endpoint and does not return a false `202 Accepted` response before the required financial
workflow exists.

## Prerequisites

- VS-08: confirm idempotency admission, replay and conflict rules.
- VS-09: durable outbox foundation.
- VS-10: provider integration foundation.

## Completion owner

VS-11 confirm-disbursement flow.

## Evidence limitation

This package contains no confirm request or response artifact. API-level amount rejection, state
rejection, financial-state absence and provider-call evidence must be completed in VS-11.

The current `package-scan.txt` confirms that VS-07 contains no confirm/disbursement route,
`DisbursementTransaction` or `OutboxEvent` runtime type, and no disbursement/outbox database table.
