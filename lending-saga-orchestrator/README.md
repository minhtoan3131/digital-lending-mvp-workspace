# lending-saga-orchestrator

Saga giữ trạng thái hồ sơ vay và điều phối các bước cần gọi nhiều hệ thống bên ngoài: thẩm định, ký hợp đồng và giải ngân. Ứng dụng chạy ở cổng 8081, chỉ nhận request từ BFF, không mở API cho ứng dụng di động.

## Trạng thái hồ sơ vay

```mermaid
stateDiagram-v2
    [*] --> PENDING_EVALUATION: nộp hồ sơ
    PENDING_EVALUATION --> APPROVED: thẩm định duyệt
    PENDING_EVALUATION --> REJECTED: thẩm định từ chối
    PENDING_EVALUATION --> MANUAL_REVIEW: cần người xét duyệt
    APPROVED --> APPROVED: ký hợp đồng (OTP)
    APPROVED --> DISBURSING: xác nhận giải ngân
    DISBURSING --> DISBURSED: Core xác nhận chuyển tiền
    DISBURSING --> DISBURSEMENT_FAILED: phí bị từ chối, hoặc Core từ chối và phí đã hoàn
```

Ký hợp đồng không phải một trạng thái riêng. Hồ sơ vẫn ở `APPROVED` và được ghi thêm thời điểm ký. Chỉ hồ sơ đã ký mới được xác nhận giải ngân.

## Các module

| Module | Làm gì |
|---|---|
| `loanapplication` | Nhận lệnh nộp hồ sơ, đọc hồ sơ, ký hợp đồng bằng OTP. |
| `underwriting` | Worker thẩm định: gọi AML, CIC, eKYC (REST) và rule engine (gRPC), rồi ghi kết quả. |
| `disbursement` | Nhận lệnh xác nhận giải ngân. Worker giải ngân thu phí (gRPC), gửi lệnh chuyển tiền tới Core Banking (REST), hoàn phí khi Core từ chối. |
| `idempotency` | Lưu idempotency key và kết quả để phát lại khi request bị gửi lại. |
| `audit` | Ghi sự kiện bảo mật, ví dụ ký sai chủ hồ sơ hoặc sai OTP. Chỉ được thêm, không có thao tác sửa hay xóa. |
| `platform`, `foundation` | Bảo mật, correlation id, xử lý lỗi, log, thời gian, persistence dùng chung trong ứng dụng. |

Mỗi module tách `domain`, `application` (port và service) và `adapter` (web, worker, persistence, client gọi Simulator). Test ArchUnit trong [`architecture/`](src/test/java/com/digitalbank/lending/saga/architecture) kiểm tra các ranh giới, trong đó có:

- domain và application không phụ thuộc Spring Web, JPA hay client gọi ra ngoài;
- controller và worker không gọi thẳng repository hay client của Simulator;
- module này không dùng phần cài đặt bên trong của module khác, chỉ dùng `api` hoặc port;
- `loanapplication` không phụ thuộc `disbursement`;
- service điều phối thẩm định và ký hợp đồng không mở transaction bao quanh lời gọi ra ngoài.

## API

Mọi request cần JWT do Keycloak cấp, kèm scope tương ứng.

| Method | Đường dẫn | Ai gọi | Làm gì |
|---|---|---|---|
| `POST` | `/internal/v1/loan-applications` | BFF | Nộp hồ sơ. Cần `X-Idempotency-Key`. Trả 202 và chuyển hồ sơ sang chờ thẩm định. |
| `GET` | `/internal/v1/loan-applications/{id}` | BFF | Đọc trạng thái hồ sơ của đúng khách hàng. |
| `POST` | `/internal/v1/loan-applications/{id}/contract-signatures` | BFF | Ký hợp đồng bằng OTP. |
| `POST` | `/internal/v1/loan-applications/{id}/disbursements` | BFF | Xác nhận giải ngân. Cần `X-Idempotency-Key`. Tạo giao dịch giải ngân cho worker xử lý. |

Danh tính khách hàng do BFF lấy từ JWT của khách và chuyển sang qua header `X-Customer-Subject` và `X-Customer-Cif-Code`. Saga không tin số tiền do client gửi lên mà so với số tiền được duyệt đã lưu.

## Worker nền

Hai worker quét PostgreSQL theo chu kỳ, nhận việc bằng `FOR UPDATE SKIP LOCKED` và giữ việc bằng lease. Nhiều instance có thể chạy cùng lúc mà không xử lý trùng.

| Cấu hình (profile `local`) | Giá trị | Ý nghĩa |
|---|---|---|
| `polling-interval` | 500ms | Chu kỳ quét việc mới của mỗi worker. |
| `lease-duration` | 15s | Thời gian một worker giữ việc. Hết hạn thì worker khác nhận lại. |
| `core-status-poll-interval` | 5s | Khoảng cách giữa hai lần hỏi Core trạng thái của lệnh chưa rõ kết quả. |
| `operator-review-after` | 30m | Quá hạn này mà kết quả vẫn chưa rõ thì giao dịch dừng tự động, chờ người vận hành. |

Lúc khởi động, ứng dụng kiểm tra các giá trị này hợp lệ với nhau, ví dụ lease phải dài hơn lời gọi ngoài chậm nhất. Cấu hình sai thì ứng dụng không khởi động.

Cách các worker xử lý request gửi lại, tranh chấp, kết quả chưa rõ và hoàn phí được trình bày ở [docs/highlights](../docs/highlights/README.md).

## Database

PostgreSQL `saga_db`, schema do Flyway quản lý trong [`db/migration`](src/main/resources/db/migration). Ngoài khóa và kiểu dữ liệu, migration dùng ràng buộc `CHECK` và `UNIQUE` để database tự chặn những trạng thái không hợp lệ, ví dụ giao dịch `COMPLETED` mà thiếu mã tham chiếu của Core.

## Chạy và test

Ứng dụng được khởi động cùng hai ứng dụng còn lại bằng `scripts/local/start-apps.sh`. Xem [README gốc](../README.md#chạy-trên-máy).

```bash
scripts/build/mvn-test.sh saga
```

```bash
scripts/build/mvn-verify.sh saga
```

Integration test dùng Testcontainers cho PostgreSQL, nên cần Docker. Chúng còn cần Keycloak local đang chạy ở `127.0.0.1:8446` để kiểm tra JWT; khởi động bằng `scripts/local/start-infra.sh`.
