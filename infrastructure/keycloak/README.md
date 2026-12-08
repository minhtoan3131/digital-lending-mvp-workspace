# Keycloak local

[`digital-lending-mvp-realm.json`](digital-lending-mvp-realm.json) là realm `digital-lending-mvp`, được Docker Compose import khi Keycloak khởi động. Keycloak chạy ở `http://127.0.0.1:8446`.

Realm có:

- hai khách hàng test: `customer-user-001`, `customer-user-002`;
- một nhân viên test: `operator-001`;
- client cho người dùng test: `local-customer-cli`, `local-operations-cli`;
- client dịch vụ: `lending-bff-gateway`, `lending-saga-orchestrator`.

Lấy token bằng [`scripts/tools/get-token.sh`](../../scripts/tools/README.md). Tên client và mật khẩu test lấy từ `.env.local` (mẫu ở `.env.local.example`).

Không đưa token thật, refresh token hay credential dùng riêng trên máy cá nhân vào file realm.
