# lending-bff-gateway

BFF (Backend for Frontend) là cửa vào duy nhất của ứng dụng di động, chạy ở cổng 8080. BFF xác thực khách hàng, kiểm tra request, gộp dữ liệu từ nhiều hệ thống thành một response vừa với màn hình, rồi chuyển các thao tác hồ sơ vay sang Saga. BFF không có database và không giữ trạng thái nghiệp vụ.

## API công khai

Mọi request cần JWT của khách hàng do Keycloak cấp. Danh tính khách luôn lấy từ token, không lấy từ body hay tham số của request.

| Method | Đường dẫn | Làm gì | Gọi tới |
|---|---|---|---|
| `GET` | `/api/v1/dashboard` | Lời chào, thông tin khách và số dư tài khoản. | CRM, Core Banking |
| `POST` | `/api/v1/documents` | Tải chứng từ (giấy tờ tùy thân, chứng minh thu nhập), tối đa 10MB. | Kho chứng từ (DMS) |
| `POST` | `/api/v1/loan-applications` | Nộp hồ sơ vay. Cần `X-Idempotency-Key`. | Saga |
| `GET` | `/api/v1/loan-applications/{id}` | Xem trạng thái hồ sơ. | Saga |
| `POST` | `/api/v1/loan-applications/{id}/contract-signatures` | Ký hợp đồng bằng OTP. | Saga |
| `POST` | `/api/v1/loan-applications/{id}/disbursements` | Xác nhận giải ngân. Cần `X-Idempotency-Key`. | Saga |

CRM, Core Banking và DMS do [`external-systems-simulator`](../external-systems-simulator) đóng vai.

## Những điểm đáng chú ý

**Dashboard vẫn trả về khi một hệ thống lỗi.** Nếu CRM lỗi, dashboard dùng lời chào mặc định. Nếu Core Banking lỗi, tài khoản được đánh dấu "không lấy được số dư", không bao giờ hiện số dư bằng 0. Khách vẫn thấy màn hình thay vì một trang lỗi. Xem [demo 01](../docs/demo/01-dashboard-degradation.md).

**Upload chứng từ dạng stream.** File đi thẳng từ request sang DMS, không bị đọc hết vào bộ nhớ. BFF chỉ nhận đúng hai trường `file` và `documentType`, bỏ phần đường dẫn trong tên file, và lấy chủ chứng từ từ JWT.

**Chặn sớm request sai.** Request thiếu hoặc sai định dạng `X-Idempotency-Key`, sai kiểu dữ liệu hay thiếu trường bắt buộc bị từ chối ngay tại BFF, không gọi sang Saga.

**Token riêng cho từng nơi nhận.** Khi gọi Saga hoặc Simulator, BFF không chuyển tiếp token của khách. BFF lấy token dịch vụ (client credentials) với scope riêng cho từng nơi, và chuyển danh tính khách sang Saga qua header `X-Customer-Subject` và `X-Customer-Cif-Code`.

**Timeout rõ ràng cho mỗi lời gọi.** Mỗi lời gọi sang Saga có connect timeout và read timeout riêng (2 đến 5 giây trong profile `local`). Hết thời gian thì BFF trả lỗi có mã rõ ràng thay vì để client chờ.

## Cấu trúc

Code chia theo tính năng (`dashboard`, `document`, `loanapplication`), mỗi tính năng tách `application` (use case và port) và `adapter` (controller, client gọi ra ngoài). Phần dùng chung trong ứng dụng nằm ở `platform` (bảo mật, correlation id, xử lý lỗi, log).

Test ArchUnit trong [`architecture/`](src/test/java/com/digitalbank/lending/bff/architecture) kiểm tra, trong đó có:

- các tính năng không phụ thuộc lẫn nhau;
- tầng application không phụ thuộc controller, HTTP hay client gọi ra ngoài;
- controller không gọi thẳng client gọi ra ngoài;
- BFF không truy cập database và không dùng code của ứng dụng khác.

## Chạy và test

Ứng dụng được khởi động cùng hai ứng dụng còn lại bằng `scripts/local/start-apps.sh`. Xem [README gốc](../README.md#chạy-trên-máy).

```bash
scripts/build/mvn-test.sh bff
```

```bash
scripts/build/mvn-verify.sh bff
```

Test giả lập Saga, CRM, Core Banking và DMS bằng MockWebServer, nên không cần ứng dụng khác chạy cùng.
