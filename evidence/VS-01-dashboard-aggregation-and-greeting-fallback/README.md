# Evidence — VS-01 Dashboard Aggregation and Greeting Fallback

## Snapshot

- Commit:
- Branch:
- Date/time:
- Environment: `macOS local, BFF + Simulator + local infrastructure`
- Simulator profile before happy path: `NONE`

## Scope

This evidence covers:

- Dashboard happy path.
- CRM unavailable greeting fallback (FUN-002).
- Generated Correlation ID propagation.
- Dashboard security and architecture automated tests.
- CRM and Core Balance call counts in the Simulator journal.
- Token-pattern checks in the scenario journals.

This evidence does not claim:

- Core Balance unavailable fallback from VS-02.
- Saga or Loan Application behavior.
- Idempotency, Outbox, or DLQ behavior.

## Automated verification

Commands:

```bash
cd lending-bff-gateway && ./mvnw verify
cd external-systems-simulator && ./mvnw verify
```

Results:

- BFF: `BUILD SUCCESS` — see `bff-verify.log`.
- Simulator: `BUILD SUCCESS` — see `simulator-verify.log`.
- Architecture/scope review: see `scope-review.txt`.

## SIT-01 — Dashboard happy path

- Command: `./scripts/test-vs-01-happy.sh`
- Correlation ID: `22d45c37-0ba3-4a8e-9829-1efb539d4290`
- Result: `VS_01_W1_HAPPY_PATH_OK`
- Response: `happy-response.json`
- Journal: `happy-journal.txt`

Checks:

- Greeting status is `AVAILABLE`.
- Balance status is `AVAILABLE`.
- `CRM_GET=1` with `SUCCESS`.
- `CORE_BALANCE_GET=1` with `SUCCESS`.
- Response and journal use the same Correlation ID.

## SIT-02 — CRM unavailable fallback

- Command: `./scripts/test-vs-01-crm-fallback.sh`
- Correlation ID: `b6a81482-63de-44a7-ae21-172d113c2c7f`
- Result: `VS_01_CRM_FALLBACK_OK`
- Response: `crm-fallback-response.json`
- Journal: `crm-fallback-journal.txt`

Checks:

- Greeting text is `Chào Quý khách`.
- Greeting status is `FALLBACK`.
- Balance remains `AVAILABLE`.
- `CRM_GET=1` with `UNAVAILABLE`.
- `CORE_BALANCE_GET=1` with `SUCCESS`.
- Client response does not contain raw provider error details.

## W3 — Generated Correlation ID

- Command: `./scripts/test-vs-01-generated-correlation.sh`
- Correlation ID: `1e42c205-10f8-42d8-be1c-5796f4a68ad5`
- Result: `VS_01_GENERATED_CORRELATION_OK`
- Response: `generated-correlation-response.json`
- Journal: `generated-correlation-journal.txt`

Checks:

- Client did not provide `X-Correlation-ID`.
- BFF generated a UUID.
- Response and both provider journal records use the generated ID.

## Security checks

- Customer Token terminates at the BFF.
- BFF provider adapters use a Simulator Service Token.
- Scenario journal outputs contain no Bearer Token or JWT-like value.
- Security errors use the safe BFF error contract.

## Architecture and state checks

- Dashboard Controller does not call provider adapters directly.
- Dashboard application code does not import provider wire models.
- BFF does not depend on Simulator or Saga source code.
- BFF has no JPA/Flyway business persistence.
- VS-01 creates no Saga, Loan Application, Outbox, or DLQ state.

## Files

- `bff-verify.log`
- `simulator-verify.log`
- `scope-review.txt`
- `happy-run.txt`
- `happy-response.json`
- `happy-journal.txt`
- `crm-fallback-run.txt`
- `crm-fallback-response.json`
- `crm-fallback-journal.txt`
- `generated-correlation-run.txt`
- `generated-correlation-response.json`
- `generated-correlation-journal.txt`
