# VS-07 coverage status

| Behavior | Status | Main evidence |
| --- | --- | --- |
| SEC-001 wrong-owner read | `COMPLETE_IN_VS07` | `service-run/owner-read-*`, `audit-events.jsonl`, `LoanApplicationOwnershipAuditIT` |
| SEC-001 wrong-owner sign | `COMPLETE_IN_VS07` | `service-run/owner-sign-*`, `audit-events.jsonl`, `LoanApplicationOwnershipAuditIT` |
| Missing resource creates no ownership audit | `COMPLETE_IN_VS07` | `service-run/missing-*-*`, `zero-audit-summary.txt`, `LoanApplicationOwnershipAuditIT` |
| Sign rejected for non-approved state | `COMPLETE_IN_VS07` | Representative `service-run/manual-review-*`, `audit-events.jsonl`, `LoanApplicationStateAuditIT` |
| Sign rejected for a different signed version | `COMPLETE_IN_VS07` | `service-run/different-version-*`, `audit-events.jsonl`, `LoanApplicationStateAuditIT` |
| Required audit persistence failure | `COMPLETE_IN_VS07` | `LoanApplicationAuditFailureIT`, `test-results-summary.txt` |
| SEC-006 strict submit fields | `COMPLETE_IN_VS07` | `SubmitLoanApplicationJsonContractWebIT`, `test-results-summary.txt` |
| SEC-006 strict sign fields | `COMPLETE_IN_VS07` | `service-run/unknown-field-*`, `SignLoanContractWebIT`, `zero-audit-summary.txt` |
| SEC-002 amount decision policy | `POLICY_READY_IN_VS07` | `DisbursementConfirmationGuardTest`, `policy-readiness.md` |
| SEC-003 confirm state and contract policy | `POLICY_READY_IN_VS07` | `DisbursementConfirmationGuardTest`, `policy-readiness.md` |
| Confirm-disbursement API | `DEFERRED_API_COMPLETION_TO_VS11` | `deferred-confirm-api.md`, `package-scan.txt` |

## Coverage interpretation

`COMPLETE_IN_VS07` means the behavior is implemented at the boundary required by VS-07 and is
supported by automated or runtime evidence.

`POLICY_READY_IN_VS07` means only the reusable decision policy is complete. It does not imply that
an HTTP endpoint, transaction, idempotency flow, outbox flow or provider integration exists.

`DEFERRED_API_COMPLETION_TO_VS11` explicitly prevents policy tests from being presented as complete
API evidence.

