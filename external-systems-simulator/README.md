# external-systems-simulator

Simulator đóng vai các hệ thống bên ngoài mà BFF và Saga cần gọi: CRM, kho chứng từ, các dịch vụ thẩm định, dịch vụ phí và Core Banking. Ứng dụng chạy ở cổng 8082 (REST) và 9092 (gRPC), có database riêng `simulator_db`.

Simulator có ba mục đích:

- chạy được toàn bộ luồng vay trên một máy, không cần hệ thống thật;
- bật lỗi theo ý muốn (trả lỗi, từ chối, trả lời quá chậm) để kiểm tra cách BFF và Saga xử lý;
- làm nguồn đối chứng độc lập: Simulator ghi lại mọi lệnh gọi nó nhận được, nên có thể kiểm tra hành vi của Saga từ phía bên kia thay vì chỉ tin dữ liệu Saga tự ghi.

## Các hệ thống được giả lập

| Hệ thống | Giao thức | Endpoint hoặc hàm | Ai gọi |
|---|---|---|---|
| CRM | REST | `GET /simulator/v1/crm/customer-records/{customerNo}` | BFF |
| Core Banking: số dư | REST | `GET /simulator/v1/core/accounts/{accountRef}/balances` | BFF |
| Kho chứng từ (DMS) | REST | `POST /simulator/v1/dms/objects` | BFF |
| AML | REST | `POST /simulator/v1/aml/screening-cases` | Saga |
| CIC | REST | `POST /simulator/v1/cic/credit-reports` | Saga |
| eKYC | REST | `POST /simulator/v1/ekyc/verification-cases` | Saga |
| Rule engine | gRPC | `Evaluate` | Saga |
| Dịch vụ phí | gRPC | `CollectFee`, `RefundFee` | Saga |
| Core Banking: chuyển tiền | REST | `POST /simulator/v1/core/transactions`, `GET /simulator/v1/core/transactions/{clientTransactionRef}` | Saga |

Mọi lời gọi cần JWT dịch vụ do Keycloak cấp, kèm scope của đúng hệ thống đó (ví dụ `simulator.fee.invoke`, `simulator.core.disburse`). Endpoint `GET /simulator/v1/_security/service-context` chỉ dùng để kiểm tra token dịch vụ, không thuộc hệ thống giả lập nào.

## Chặn trùng như hệ thống thật

Dịch vụ phí và Core Banking chặn lệnh trùng bằng ràng buộc của database, giống cách một hệ thống thật cần làm:

- **Thu phí:** mã thao tác (`fee_operation_id`) do bên gọi gửi là khóa chính. Gửi lại cùng mã thì nhận lại kết quả cũ, không thu lần hai.
- **Hoàn phí:** mỗi khoản phí chỉ có tối đa một lần hoàn (`UNIQUE (fee_operation_id)`).
- **Chuyển tiền:** mã tham chiếu của bên gửi (`client_transaction_ref`) là khóa chính. Lệnh đến muộn hoặc gửi lại không tạo giao dịch thứ hai. Bên gửi tra được trạng thái theo chính mã đó.

Saga dựa vào các hành vi này khi gửi lại hoặc hỏi lại trạng thái. Xem [Idempotency](../docs/highlights/idempotency.md) và [Không đoán khi không biết](../docs/highlights/unknown-outcome.md).

## Lỗi giả lập

Một công tắc chung, lưu trong database, quyết định Simulator đang giả lập lỗi nào. Mặc định là `NONE`. Cách hệ thống phản ứng với từng lỗi được trình bày ở [Kiểm thử bằng lỗi có chủ đích](../docs/highlights/fault-injection.md).

| Lỗi | Hành vi |
|---|---|
| `CRM_UNAVAILABLE` | CRM trả lỗi 503 ngay. |
| `CORE_BALANCE_UNAVAILABLE` | Core trả lỗi 503 khi hỏi số dư. |
| `AML_HARD_HIT` | AML báo khách nằm trong danh sách cấm. |
| `CIC_TIMEOUT` | CIC giữ request cho tới khi bên gọi hết thời gian chờ. |
| `RULE_REJECT` | Rule engine từ chối hồ sơ. |
| `FEE_DECLINED` | Dịch vụ phí từ chối các lệnh thu phí mới. |
| `FEE_UNAVAILABLE` | Dịch vụ phí trả lỗi gRPC `UNAVAILABLE` ngay cho cả thu phí và hoàn phí, không lưu gì. |
| `CORE_UNKNOWN_OUTCOME` | Core lưu giao dịch chuyển tiền, rồi trả lời chậm hơn thời gian chờ của bên gọi: tiền đã chuyển nhưng bên gọi không biết. |
| `CORE_REJECTED` | Core từ chối dứt khoát các lệnh chuyển tiền mới. |

Enum `SimulatorFaultProfile` còn khai báo `DMS_UNAVAILABLE` và `UNDERWRITING_PROVIDER_UNAVAILABLE`, nhưng chưa hệ thống giả lập nào phản ứng với hai giá trị này: bật lên thì Simulator vẫn trả lời bình thường.

Xem và đổi lỗi đang bật:

```bash
scripts/tools/simulator-profile.sh show
```

```bash
scripts/tools/simulator-profile.sh set CORE_UNKNOWN_OUTCOME
```

```bash
scripts/tools/simulator-profile.sh reset
```

Công tắc dùng chung cho mọi bên gọi, nên không chạy hai demo cùng lúc. Các demo tự bật lỗi cần thiết và đặt lại `NONE` khi kết thúc.

## Journal

Mỗi lệnh gọi được ghi một dòng vào bảng `simulator_call_journal`: tên lệnh, correlation id, mã thao tác, kết quả và thời điểm. Journal không lưu payload gốc. Phần mô tả ngắn được che token, mật khẩu và secret trước khi ghi.

```bash
scripts/tools/simulator-journal.sh list --correlation-id <ID>
```

Các demo dùng journal để chứng minh, ví dụ, Core chỉ nhận đúng một lệnh chuyển tiền dù Saga đã hỏi lại trạng thái nhiều lần.

## Cấu trúc

Mỗi hệ thống giả lập là một package riêng (`crm`, `core`, `dms`, `aml`, `cic`, `ekyc`, `rule`, `fee`). Package `underwriting` giữ phần kiểm tra request và định dạng lỗi dùng chung của AML, CIC và eKYC. Phần dùng chung còn lại nằm ở `fault` (lỗi giả lập), `journal`, `seed` (ghi nhận seed kỹ thuật ban đầu, chạy lặp lại không gây trùng), `platform` (bảo mật, gRPC, persistence, lưu file) và `admin` (lệnh dòng lệnh mà các script trong `scripts/tools/` dùng). Test ArchUnit nằm ở [`architecture/`](src/test/java/com/digitalbank/lending/simulator/architecture).

## Chạy và test

Ứng dụng được khởi động cùng hai ứng dụng còn lại bằng `scripts/local/start-apps.sh`. Xem [README gốc](../README.md#chạy-trên-máy).

```bash
scripts/build/mvn-test.sh simulator
```

```bash
scripts/build/mvn-verify.sh simulator
```

Integration test dùng Testcontainers cho PostgreSQL, nên cần Docker.
