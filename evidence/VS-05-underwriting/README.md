# VS-05 Underwriting Execution Evidence

- Implementation commit: 24ce8bfb6a688d9dc4be88b77ad402d36a491c99
- Evidence date: 2026-08-19
- PostgreSQL version: 16.14
- Runtime profile: local

## Verified flow

```text
Customer HTTP
→ BFF public submit and service authentication
→ Saga durable underwriting intent
→ scheduled worker with active lease
→ Simulator AML/CIC/eKYC REST and Rule gRPC
→ Saga terminal transaction
→ PostgreSQL application/execution state
→ Simulator call journal
```

## Verified scenarios

- Baseline reaches APPROVED with approvedAmount=50000000 and calls AML, CIC,
  eKYC, and Rule exactly once in order.
- FUN-006 AML hard hit reaches REJECTED and calls only AML.
- FUN-007 CIC timeout reaches MANUAL_REVIEW and calls only AML and CIC.
- FUN-008 Rule reject reaches REJECTED and calls all four providers once.
- Every terminal execution releases its lease and keeps one execution per application.
- Provider operation IDs remain stable per execution and step.
- Original submit returns HTTP 202 PENDING_EVALUATION.
- Replay after terminal state returns the original PENDING_EVALUATION snapshot
  and creates no provider call.

## Recovery and boundary evidence

- Two concurrent workers have one active claim winner.
- An expired lease can be reclaimed without creating another execution.
- Checkpoint and finish update zero rows at exact lease expiry.
- A worker created after durable intent persistence completes the pipeline.
- Four steps complete with maxAttempts=3 because the counter is per-step.
- Terminal transaction failure rolls back application and execution together.
- Token cache, refresh, exact scope, and safe failure matrix passes.
- AML, CIC, eKYC, and Rule malformed-response matrix passes.

## Absence and safety

- No disbursement, fee, financial Outbox, or DLQ state is created.
- No unexpected provider call occurs after an early-stop decision.
- Evidence contains no token, client secret, raw request body, customer subject,
  CIF, raw provider payload, or full database dump.

## Evidence files

- `scenario-*/summary.txt`: safe public and durable outcome summary.
- `scenario-*/original-response.json`: initial public 202 acceptance.
- `scenario-*/replay-response.json`: stable idempotency replay.
- `scenario-*/journal.txt`: sanitized ordered provider journal.
- `service-integration-summary.txt`: four-scenario acceptance result.
- `absence-checks.txt`: duplicate, financial, provider, and no-leak assertions.
- `runtime-versions.txt`: implementation SHA and local runtime versions.
- `sensitive-data-scan.txt`: evidence sanitization result.
- `test-results-summary.txt`: aggregate Maven test counts from generated reports.
- `concurrency-recovery-summary.txt`: exact lease, claim, recovery, and rollback cases.
- `token-and-soft-acl-summary.txt`: token cache/refresh and four-provider malformed matrix.
- `*-verify.log`: complete module test reports.
- `regression-summary.log`: focused prior behavior regression.
- `scope-review.txt`: source-level absence review.

## Sanitization

Do not commit JWTs, Authorization headers, client secrets, raw request bodies,
raw customer identity, full application logs, stack traces, or database dumps.
