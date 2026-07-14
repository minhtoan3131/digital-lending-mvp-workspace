# `test-vs-01-happy.sh`

## 1. Mục đích

`test-vs-01-happy.sh` dùng để chạy service integration test (kiểm thử tích hợp giữa các service) cho Dashboard happy path của VS-01.

Script kiểm tra luồng thật:

```text
Customer Token
→ lending-bff-gateway
→ CRM Simulator
→ Core Balance Simulator
→ Dashboard response
→ Simulator call journal
```

Script chứng minh các hành vi chính:

```text
GET /api/v1/dashboard trả HTTP 200.
Greeting lấy tên khách hàng từ CRM.
Số dư khả dụng lấy từ Core Balance.
Correlation ID được truyền qua toàn bộ request.
CRM_GET được gọi đúng một lần.
CORE_BALANCE_GET được gọi đúng một lần.
Simulator journal không chứa Bearer Token hoặc dữ liệu giống JWT.
```

Script này chỉ kiểm tra happy path. Nó chưa kiểm tra CRM fallback hoặc Core Balance unavailable.

---

## 2. Vị trí file

```text
scripts/test-vs-01-happy.sh
```

Chạy từ workspace root:

```bash
./scripts/test-vs-01-happy.sh
```

---

## 3. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. Docker Desktop đang chạy.
4. PostgreSQL và Keycloak local đã sẵn sàng.
5. lending-bff-gateway đang chạy.
6. external-systems-simulator đang chạy.
7. Keycloak realm có cấu hình W0 mới nhất.
8. Customer Token có claim primaryAccountRef.
9. BFF Service Token có Simulator scopes và audience phù hợp.
```

Các command cần có trên máy:

```text
curl
jq
uuidgen
```

`curl` và `uuidgen` có sẵn trên macOS. Có thể cài `jq` bằng Homebrew:

```bash
brew install jq
```

---

## 4. Quy trình chạy thông thường

Khởi động hạ tầng local:

```bash
./scripts/start-local.sh
```

Kiểm tra hạ tầng:

```bash
./scripts/health-check.sh
```

Khởi động các application:

```bash
./scripts/start-apps.sh
```

Sau khi BFF và Simulator đã trả health `UP`, chạy:

```bash
./scripts/test-vs-01-happy.sh
```

Sau khi kiểm tra xong, có thể dừng application và hạ tầng:

```bash
./scripts/stop-apps.sh
./scripts/stop-local.sh
```

---

## 5. Script thực hiện những bước nào?

### 5.1. Kiểm tra `.env.local`

Script tìm file:

```text
.env.local
```

Nếu file không tồn tại, script dừng với lỗi:

```text
ERROR: .env.local not found.
```

Có thể tạo file từ mẫu:

```bash
cp .env.local.example .env.local
chmod 600 .env.local
```

Cần kiểm tra lại các giá trị trong `.env.local` trước khi chạy.

---

### 5.2. Kiểm tra command cần thiết

Script kiểm tra:

```text
curl
jq
uuidgen
```

Nếu thiếu command, script dừng với lỗi dạng:

```text
ERROR: jq is required.
```

---

### 5.3. Load biến môi trường

Script load các biến trong:

```text
.env.local
```

Các port được sử dụng:

```text
BFF_SERVER_PORT
SIMULATOR_SERVER_PORT
```

Giá trị mặc định:

```text
BFF_SERVER_PORT=8080
SIMULATOR_SERVER_PORT=8082
```

Các URL mặc định:

```text
BFF        → http://127.0.0.1:8080
Simulator  → http://127.0.0.1:8082
```

---

### 5.4. Tạo Correlation ID

Script tạo một UUID mới bằng:

```bash
uuidgen
```

Sau đó chuyển UUID thành chữ thường.

Ví dụ:

```text
3067b725-f8a1-4d17-bb36-6492c2cc2a7e
```

Correlation ID này được:

```text
Gửi tới BFF qua X-Correlation-ID.
Truyền từ BFF tới CRM Simulator.
Truyền từ BFF tới Core Balance Simulator.
Trả lại trong Dashboard response.
Dùng để tìm Simulator journal record.
```

---

### 5.5. Kiểm tra health endpoint

Script kiểm tra:

```text
BFF /actuator/health
Simulator /actuator/health
```

Hai endpoint phải trả:

```json
{
  "status": "UP"
}
```

Nếu một application chưa sẵn sàng, script dừng trước khi gọi Dashboard.

Có thể kiểm tra thủ công:

```bash
curl -fsS http://127.0.0.1:8080/actuator/health | jq .
curl -fsS http://127.0.0.1:8082/actuator/health | jq .
```

---

### 5.6. Lấy Customer Token

Script chạy:

```bash
./scripts/get-token.sh customer --raw
```

Token được giữ trong biến shell:

```text
CUSTOMER_TOKEN
```

Script không in Customer Token ra terminal.

Customer Token phải có tối thiểu:

```text
sub
cifCode=CIF000001
primaryAccountRef=ACC-000001
scope chứa lending.dashboard.read
audience chứa lending-bff-gateway
```

---

### 5.7. Reset Simulator fault profile và journal

Trước khi gọi Dashboard, script chạy:

```bash
./scripts/simulator-profile.sh reset
./scripts/simulator-journal.sh reset
```

Mục đích:

```text
Đưa Simulator về hành vi bình thường.
Xóa journal cũ.
Giúp call count của lần test hiện tại rõ ràng.
```

Lưu ý quan trọng:

```text
Script làm thay đổi trạng thái local.
Script reset fault profile.
Script xóa toàn bộ Simulator call journal hiện tại.
```

Không chạy script nếu cần giữ lại journal local cũ.

---

### 5.8. Gọi Dashboard API

Script gửi request:

```http
GET /api/v1/dashboard
Authorization: Bearer <customer-token>
X-Correlation-ID: <generated-uuid>
```

URL mặc định:

```text
http://127.0.0.1:8080/api/v1/dashboard
```

Customer Token chỉ được gửi tới BFF.

BFF phải dùng Service Token riêng khi gọi Simulator. BFF không được forward Customer Token xuống CRM hoặc Core Balance.

---

### 5.9. Kiểm tra Dashboard response

Script dùng `jq` để kiểm tra các field:

```text
data.greeting.text = "Chào Nguyễn Văn A"
data.greeting.sourceStatus = "AVAILABLE"
data.account.accountId = "ACC-000001"
data.account.balanceStatus = "AVAILABLE"
data.account.availableBalance = 25000000
data.account.currency = "VND"
meta.correlationId = correlation ID của request
```

Response mong đợi:

```json
{
  "data": {
    "greeting": {
      "text": "Chào Nguyễn Văn A",
      "sourceStatus": "AVAILABLE"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "AVAILABLE",
      "availableBalance": 25000000,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "<generated-uuid>",
    "timestamp": "<iso-8601-time>"
  }
}
```

Nếu một field không đúng, `jq` trả exit code khác `0` và script dừng.

---

### 5.10. Đọc Simulator journal

Script tìm journal bằng:

```bash
./scripts/simulator-journal.sh list \
  --correlation-id <generated-uuid>
```

Sau đó đếm:

```text
CRM_GET
CORE_BALANCE_GET
```

Kết quả bắt buộc:

```text
CRM_GET=1
CORE_BALANCE_GET=1
```

Nếu call count không đúng, script báo:

```text
ERROR: expected CRM_GET=1 and CORE_BALANCE_GET=1.
```

---

### 5.11. Kiểm tra token không xuất hiện trong journal

Script tìm hai dạng dữ liệu nguy hiểm:

```text
Bearer <value>
Chuỗi có dạng bắt đầu bằng eyJ giống JWT
```

Nếu tìm thấy, script dừng với lỗi:

```text
ERROR: the Simulator journal contains token data.
```

Kiểm tra này giúp bảo vệ nguyên tắc:

```text
Simulator journal không được lưu Authorization header.
Simulator journal không được lưu Customer Token.
Simulator journal không được lưu Service Token.
```

---

## 6. Output thành công

Khi tất cả kiểm tra đều pass, script in:

```text
VS_01_W1_HAPPY_PATH_OK correlationId=<uuid> CRM_GET=1 CORE_BALANCE_GET=1
```

Ví dụ:

```text
VS_01_W1_HAPPY_PATH_OK correlationId=3067b725-f8a1-4d17-bb36-6492c2cc2a7e CRM_GET=1 CORE_BALANCE_GET=1
```

Sau đó script in Dashboard response đã được format bằng `jq`.

Dòng quan trọng nhất là:

```text
VS_01_W1_HAPPY_PATH_OK
```

Nếu không có dòng này, không nên kết luận happy path đã pass.

---

## 7. Output thất bại thường gặp

### 7.1. Thiếu `.env.local`

Lỗi:

```text
ERROR: .env.local not found.
```

Cách xử lý:

```bash
cp .env.local.example .env.local
chmod 600 .env.local
```

---

### 7.2. BFF hoặc Simulator chưa chạy

Lệnh health có thể thất bại mà không có dòng success.

Kiểm tra:

```bash
curl -v http://127.0.0.1:8080/actuator/health
curl -v http://127.0.0.1:8082/actuator/health
```

Xem log:

```bash
tail -f .local/app-logs/lending-bff-gateway.log
tail -f .local/app-logs/external-systems-simulator.log
```

---

### 7.3. Customer Token bị từ chối

Dashboard có thể trả `401 Unauthorized`.

Kiểm tra:

```text
Keycloak realm đã được cập nhật chưa?
Token có primaryAccountRef chưa?
Token có đúng issuer không?
Token có audience lending-bff-gateway không?
Token có hết hạn không?
```

Không nên bỏ validation để token cũ được chấp nhận. Cần sửa Keycloak fixture hoặc cập nhật live realm.

---

### 7.4. Customer Token thiếu scope

Dashboard trả:

```text
403 Forbidden
```

Token cần có:

```text
lending.dashboard.read
```

---

### 7.5. BFF không lấy được Service Token

BFF có thể trả lỗi downstream hoặc lỗi nội bộ.

Kiểm tra:

```text
BFF_SERVICE_CLIENT_ID
BFF_SERVICE_CLIENT_SECRET
KEYCLOAK_TOKEN_ENDPOINT
BFF_TO_SIMULATOR_TOKEN_SCOPES
```

Service Token cần có:

```text
scope chứa simulator.crm.read
scope chứa simulator.core.balance.read
audience chứa external-systems-simulator
```

---

### 7.6. Simulator trả `403 Forbidden`

Kiểm tra scope theo endpoint:

```text
CRM endpoint          → simulator.crm.read
Core Balance endpoint → simulator.core.balance.read
```

BFF phải gửi Service Token, không phải Customer Token.

---

### 7.7. Response không đúng fixture

Nếu `jq` dừng script, kiểm tra response thủ công:

```bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
CORRELATION_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"

curl -sS \
  -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
  -H "X-Correlation-ID: ${CORRELATION_ID}" \
  http://127.0.0.1:8080/api/v1/dashboard | jq .
```

Không in biến `CUSTOMER_TOKEN` ra terminal.

---

### 7.8. Journal count không đúng

Kiểm tra journal theo correlation ID:

```bash
./scripts/simulator-journal.sh list \
  --correlation-id <correlation-id>
```

Kết quả cần có đúng hai logical call:

```text
CRM_GET
CORE_BALANCE_GET
```

Mỗi call phải xuất hiện đúng một lần.

---

## 8. Phạm vi kiểm tra

Script xác nhận:

```text
Dashboard happy path.
Customer authentication.
Dashboard authorization.
CRM active fixture.
Core Balance active fixture.
Service Token cho outbound call.
Correlation ID propagation.
Dashboard response contract.
Simulator journal call count.
Không có token trong journal output.
```

Script không xác nhận:

```text
CRM 404 fallback.
CRM timeout fallback.
CRM inactive hoặc closed fallback.
Core Balance unavailable.
Retry.
Circuit breaker.
Saga flow.
Loan application flow.
Document upload.
Idempotency.
Outbox hoặc DLQ.
```

Các hành vi fallback thuộc work package hoặc vertical slice sau.

---

## 9. Lưu ý về evidence

Script hiện không tự ghi evidence ra file.

Nếu cần lưu output thủ công:

```bash
./scripts/test-vs-01-happy.sh \
  | tee .local/test-vs-01-happy-output.txt
```

Không lưu Customer Token hoặc Service Token vào evidence.

Evidence tối thiểu nên có:

```text
Dòng VS_01_W1_HAPPY_PATH_OK.
Dashboard response.
Correlation ID.
CRM_GET=1.
CORE_BALANCE_GET=1.
Xác nhận journal không chứa token.
```

---

## 10. Tóm tắt nhanh

Lệnh chạy:

```bash
./scripts/test-vs-01-happy.sh
```

Điều kiện chính:

```text
Local infrastructure đang chạy.
BFF đang UP.
Simulator đang UP.
Keycloak có cấu hình W0 mới nhất.
```

Kết quả pass:

```text
VS_01_W1_HAPPY_PATH_OK
CRM_GET=1
CORE_BALANCE_GET=1
```

Lưu ý:

```text
Script reset fault profile và xóa Simulator call journal trước khi test.
Script chỉ kiểm tra W1 happy path.
```