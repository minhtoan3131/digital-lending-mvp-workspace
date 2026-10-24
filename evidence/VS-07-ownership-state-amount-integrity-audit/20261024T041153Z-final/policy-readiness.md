# Confirm policy readiness

Coverage status: `POLICY_READY_IN_VS07`

## Proven behavior

- An approved, signed application with an equal presented amount returns `ALLOWED`.
- A non-approved application is rejected before contract and amount checks.
- An unsigned approved application is rejected before the amount check.
- A presented amount different from the canonical approved amount returns
  `APPROVED_AMOUNT_MISMATCH`.
- Evaluation does not change the input `LoanApplicationData`.
- The policy has no Spring, HTTP, JPA, audit, idempotency, outbox, fee or provider dependency.

## Automated evidence

- `DisbursementConfirmationGuardTest` protects the decision order, supported outcomes and input
  immutability.
- `SagaArchitectureTest.disbursement_confirmation_policy_must_remain_pure` protects the dependency
  boundary.
- `test-results-summary.txt` records successful focused and full Saga verification.

## Limitation

No public or internal confirm endpoint was invoked. VS-07 does not claim a confirm HTTP response,
financial-state transition, idempotency behavior, outbox event or provider interaction.

API-level completion belongs to VS-11 after the VS-08, VS-09 and VS-10 prerequisites are complete.

