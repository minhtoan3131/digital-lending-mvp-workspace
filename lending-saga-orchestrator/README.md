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

Đã triển khai: LoanApplication, durable idempotency, underwriting orchestration, contract signing, Security Audit và xác nhận giải ngân (confirm disbursement).

Chưa triển khai: phần còn lại của Disbursement Saga, Transactional Outbox, polling, compensation, recovery, DLQ và manual resolution.

