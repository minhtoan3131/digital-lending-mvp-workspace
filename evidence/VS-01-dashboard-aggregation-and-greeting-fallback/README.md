# Evidence — VS-01 Dashboard Aggregation và Greeting Fallback

## Thông tin snapshot

- Commit:
- Branch:
- Ngày/giờ:
- Môi trường: `môi trường local trên macOS, gồm BFF, Simulator và local infrastructure`
- Simulator profile trước happy path: `NONE`

## Phạm vi evidence

Gói evidence này bao phủ:

- Dashboard happy path.
- Greeting fallback khi CRM unavailable (FUN-002).
- Sự lan truyền của correlation ID do BFF tự sinh.
- Automated test về security và architecture của Dashboard.
- Số lần gọi CRM và Core Balance trong Simulator journal.
- Kiểm tra token pattern trong journal của các kịch bản.

Gói evidence này không tuyên bố bao phủ:

- Core Balance unavailable fallback thuộc VS-02.
- Behavior của Saga hoặc Loan Application.
- Behavior của Idempotency, Outbox hoặc DLQ.

## Automated verification

Các lệnh đã sử dụng:

```bash
cd lending-bff-gateway && ./mvnw verify
cd external-systems-simulator && ./mvnw verify
```

Kết quả:

- BFF: `BUILD SUCCESS` — xem `bff-verify.log`.
- Simulator: `BUILD SUCCESS` — xem `simulator-verify.log`.
- Architecture/scope review: xem `scope-review.txt`.

## SIT-01 — Dashboard happy path

- Lệnh: `./scripts/test-vs-01-happy.sh`
- Correlation ID: `22d45c37-0ba3-4a8e-9829-1efb539d4290`
- Kết quả: `VS_01_W1_HAPPY_PATH_OK`
- Response: `happy-response.json`
- Journal: `happy-journal.txt`

Các kiểm tra:

- Greeting status là `AVAILABLE`.
- Balance status là `AVAILABLE`.
- `CRM_GET=1` với result status `SUCCESS`.
- `CORE_BALANCE_GET=1` với result status `SUCCESS`.
- Response và journal sử dụng cùng một correlation ID.

## SIT-02 — CRM unavailable fallback

- Lệnh: `./scripts/test-vs-01-crm-fallback.sh`
- Correlation ID: `b6a81482-63de-44a7-ae21-172d113c2c7f`
- Kết quả: `VS_01_CRM_FALLBACK_OK`
- Response: `crm-fallback-response.json`
- Journal: `crm-fallback-journal.txt`

Các kiểm tra:

- Greeting text là `Chào Quý khách`.
- Greeting status là `FALLBACK`.
- Balance vẫn có status `AVAILABLE`.
- `CRM_GET=1` với result status `UNAVAILABLE`.
- `CORE_BALANCE_GET=1` với result status `SUCCESS`.
- Client response không chứa raw provider error detail.

## W3 — Correlation ID do BFF tự sinh

- Lệnh: `./scripts/test-vs-01-generated-correlation.sh`
- Correlation ID: `1e42c205-10f8-42d8-be1c-5796f4a68ad5`
- Kết quả: `VS_01_GENERATED_CORRELATION_OK`
- Response: `generated-correlation-response.json`
- Journal: `generated-correlation-journal.txt`

Các kiểm tra:

- Client không cung cấp `X-Correlation-ID`.
- BFF tự sinh một UUID.
- Response và hai provider journal record cùng sử dụng ID được BFF sinh ra.

## Kiểm tra bảo mật

- Customer Token kết thúc tại BFF và không được truyền tiếp đến provider.
- BFF provider adapter sử dụng Simulator Service Token.
- Journal output của các kịch bản không chứa Bearer Token hoặc giá trị có dạng JWT.
- Security error sử dụng BFF error contract an toàn.

## Kiểm tra architecture và state

- Dashboard Controller không gọi trực tiếp provider adapter.
- Dashboard application code không import provider wire model.
- BFF không phụ thuộc vào source code của Simulator hoặc Saga.
- BFF không có JPA/Flyway business persistence.
- VS-01 không tạo Saga, Loan Application, Outbox hoặc DLQ state.

## Danh sách file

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
