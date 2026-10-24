# VS-07 final acceptance evidence

Run ID: `20261024T041153Z-final`  
Captured at: `2026-10-24T04:15:36Z`  
Source commit: `fbb62c9bb56979cac7fa31df26f802ffe39a7f61`  
Environment: local macOS, Java 21, PostgreSQL 16.14

## Result

- Saga focused unit, architecture and integration gates: `PASS`.
- BFF focused architecture and web gates: `PASS`.
- Saga full verification: `PASS`.
- BFF full verification: `PASS`.
- Wrong-owner read and sign: `PASS`; each request created exactly one required audit event.
- Missing read and sign: `PASS`; both requests created zero audit events.
- Sign state and version rejection: `PASS`; each rejection created the expected state-guard audit.
- Strict submit and sign request handling: `PASS`; unknown fields were rejected at the BFF boundary.
- Required audit failure behavior: `PASS` through automated integration tests.
- Confirm decision policy: `POLICY_READY_IN_VS07`.
- Confirm API: `DEFERRED_API_COMPLETION_TO_VS11`.

## Evidence map

- `test-results-summary.txt`: focused and full automated verification gates.
- `migration-summary.txt`: successful V6 migration, audit table shape and financial-table absence.
- `service-run/`: the minimal public BFF-to-Saga evidence for ownership, missing-resource, state,
  version-conflict and strict-field scenarios.
- `audit-events.jsonl`: required audit rows selected by correlation ID with principal IDs redacted.
- `zero-audit-summary.txt`: scenarios that must not create canonical audit rows.
- `coverage-status.md`: final coverage status for each VS-07 behavior group.
- `policy-readiness.md`: confirm policy proof and its explicit limits.
- `deferred-confirm-api.md`: handoff of confirm API completion to VS-11.
- `package-scan.txt`: absence of partial confirm routes and financial runtime implementation.
- `sensitive-data-scan.txt`: final privacy scan result.

The local fixtures were created through the existing VS-05 underwriting flow, but its 20 generated
artifacts are not duplicated in this package. Successful signing, authentication and concurrency
artifacts from the reused VS-06 acceptance script are also omitted because those behaviors already
belong to VS-06 regression. Their aggregate result remains recorded in
`service-run/service-integration-summary.txt` and `test-results-summary.txt`.

The retained runtime files are intentionally limited to:

- wrong-owner and missing read/sign responses;
- one representative non-approved state rejection with database snapshots;
- one signed-version conflict;
- one strict unknown-field rejection;
- the service summary and runtime versions.

## Important limitations

No public or internal confirm-disbursement endpoint was invoked. This package does not claim a
confirm HTTP contract, financial transaction, outbox record, Fee/Core call or provider call.

Raw tokens, OTP values, customer subjects, CIF values, raw requests, application logs, stack traces
and SQL errors are not included. Principal IDs exported from the audit table are replaced with
`REDACTED`.

