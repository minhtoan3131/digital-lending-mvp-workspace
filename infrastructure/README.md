# Infrastructure

Thư mục này chứa cấu hình và tài nguyên phục vụ môi trường hạ tầng local của MVP.

Phạm vi của thư mục này là local infrastructure, bao gồm:

- certificate local;
- Keycloak realm import/export;
- PostgreSQL initialization;
- sample config hoặc sample request không nhạy cảm.

Thư mục này không chứa source code của ba deployable unit:

- lending-bff-gateway;
- lending-saga-orchestrator;
- external-systems-simulator.

Thư mục này không phải Maven project, không phải Java module và không được dùng để tạo shared runtime library.

## Cấu trúc

```text
infrastructure/
├── certs/
├── keycloak/
├── postgres/
└── samples/
````

## Ranh giới trách nhiệm

### certs/

Chứa quy ước, hướng dẫn hoặc output certificate local phục vụ Docker Compose và test local.

Không commit private key, certificate cá nhân, secret thật hoặc material nhạy cảm.

### keycloak/

Chứa file realm export/import cho Keycloak local.

Không hardcode secret thật dùng riêng trên máy cá nhân.

### postgres/

Chứa init script phục vụ tạo logical database, user và quyền local cho PostgreSQL.

Không chứa migration nghiệp vụ của Saga hoặc Simulator.

### samples/

Chứa sample config hoặc sample request không nhạy cảm.

Không chứa token, OTP, secret, raw PII hoặc document binary.
EOF
