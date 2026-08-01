# VS-04 Submit Loan Application Evidence

- Implementation commit: a4332dda6da30989c5f3aca3657d5f608adb9099
- Evidence date:
- Runtime profile: local
- PostgreSQL version:
- Document source:

## Verified flow

~~~text
Customer HTTP
→ BFF JWT security and public submit API
→ BFF Service Token
→ real Saga internal HTTP API
→ Saga transaction
→ PostgreSQL saga_db
→ public Client response
~~~

## Verified outcomes

- Original submission returns HTTP 202 with replay=false.
- Saga stores one PENDING_EVALUATION application and one document reference.
- Saga stores one COMPLETED idempotency record with the expected hash and snapshot.
- Stored subject and CIF match the verified Customer JWT claims.
- Repeating the same key and payload returns the original acceptance with replay=true.
- Reusing the key with a different amount returns IDEMPOTENCY_PAYLOAD_CONFLICT.
- Replay and conflict do not change the original durable state.
- Missing key and missing Customer Token are rejected before persistence.
- No Simulator provider call or financial state is created.
- Evidence contains no token, secret, raw body, customer subject, or CIF value.

## Document reference limitation

Submit treats documentId as an opaque reference. This evidence records whether
the ID came from VS-03 or a local fixture. It does not claim that VS-04 verified
DMS existence, ownership, metadata, or binary content.

## Evidence files

- request-metadata.txt: safe identifiers and independent hash oracle.
- original/replay/conflict response and header files: public contract evidence.
- validation-response.json and security-response.json: boundary rejection.
- database-state.txt: selected durable state and counts.
- absence-checks.txt: provider, financial-state, and no-leak checks.
- automated-test-metadata.txt: commit, profile, PostgreSQL version, endpoints.
- service-integration-run.txt: automated scenario result.
- module verify logs, prior-slice-regression.log, and scope-review.txt.

## Commands

~~~bash
VS04_EVIDENCE_DIR="evidence/VS-04-submit-application" \
VS04_DOCUMENT_ID="<document-id-from-vs03>" \
  ./scripts/test-vs-04-submit-application.sh

(cd lending-bff-gateway && ./mvnw clean verify)
(cd lending-saga-orchestrator && ./mvnw clean verify)
(cd external-systems-simulator && ./mvnw clean verify)

./scripts/test-vs-01-happy.sh
./scripts/test-vs-01-crm-fallback.sh
./scripts/test-vs-02-balance-unavailable.sh
./scripts/test-vs-03-document-upload.sh
~~~

## Sanitization

Do not commit tokens, secrets, raw request bodies, raw loan purpose, settlement
account, customer subject, CIF, application logs, stack traces, database dumps,
or absolute local paths.
