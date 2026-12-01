# Digital Lending Gateway & Omnichannel BFF

Workspace triển khai MVP cho quy trình vay tiêu dùng số.

## Codebase model

Codebase sử dụng mô hình Polyrepo-in-Monorepo Workspace:

- Một Git repository ở workspace root.
- Ba application độc lập.
- Mỗi application có build lifecycle và deployment artifact riêng.
- Workspace root không phải Maven project.
- Không sử dụng parent pom.xml.
- Không sử dụng shared runtime module giữa các application.

## Applications

| Application | Trách nhiệm chính |
| --- | --- |
| `lending-bff-gateway` | Experience API Layer và customer-facing boundary |
| `lending-saga-orchestrator` | Business process, state machine và Saga orchestration |
| `external-systems-simulator` | Giả lập các external systems và fault behavior |

## Workspace directories

| Directory | Mục đích |
| --- | --- |
| `infrastructure/` | Cấu hình hạ tầng local |
| `scripts/` | Script hạ tầng local, build, công cụ và demo (xem `scripts/README.md`) |
| `evidence/` | Kết quả build, test và demo |
| `docs/` | Tài liệu nguồn và ADR của dự án |
