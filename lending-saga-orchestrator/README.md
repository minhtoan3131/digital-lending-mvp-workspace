# lending-saga-orchestrator

Process API Layer và Saga Orchestrator của Digital Lending MVP.

## Trách nhiệm kiến trúc

Saga chịu trách nhiệm cho:

- Business state của LoanApplication.
- Durable idempotency.
- Underwriting orchestration.
- Contract signing state.
- Disbursement Saga.
- Transactional Outbox.
- Polling.
- Compensation.
- Recovery.
- DLQ.
- Manual resolution.
- Security Audit.
- Soft ACL cho AML, CIC, eKYC, Rule Engine, Fee Service và Core Banking.

Các capability trên chưa được triển khai trong skeleton Giai đoạn 1.

