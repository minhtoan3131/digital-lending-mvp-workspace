# <code>test-vs-01-crm-fallback.sh</code>

## 1. Mục đích

<code>test-vs-01-crm-fallback.sh</code> dùng để chạy service integration test (kiểm thử tích hợp giữa các service) cho CRM greeting fallback của VS-01.

Script kiểm tra luồng thật:

~~~text
Customer Token
→ lending-bff-gateway
→ CRM Simulator đang bật CRM_UNAVAILABLE
→ CRM trả lỗi kỹ thuật
→ BFF dùng greeting fallback
→ BFF vẫn gọi Core Balance Simulator
→ Dashboard trả HTTP 200
→ Simulator call journal ghi cả CRM và Core Balance
~~~

Script chứng minh:

~~~text
CRM unavailable không làm toàn bộ Dashboard bị lỗi.
Greeting được thay bằng "Chào Quý khách".
Greeting sourceStatus là FALLBACK.
Core Balance vẫn được gọi và vẫn AVAILABLE.
Correlation ID được truyền qua toàn bộ request.
CRM_GET được gọi đúng một lần và có resultStatus=UNAVAILABLE.
CORE_BALANCE_GET được gọi đúng một lần và có resultStatus=SUCCESS.
Client response không chứa raw provider error.
Simulator journal không chứa Bearer Token hoặc dữ liệu giống JWT.
~~~

Script này kiểm tra scenario FUN-002 của VS-01.

---

## 2. Vị trí file

~~~text
scripts/test-vs-01-crm-fallback.sh
~~~

Chạy từ workspace root:

~~~bash
./scripts/test-vs-01-crm-fallback.sh
~~~

Script không nhận argument.

---

## 3. Phạm vi kiểm tra

Script kiểm tra:

~~~text
Customer authentication.
Dashboard authorization.
CRM unavailable fault profile.
CRM fallback behavior trong BFF.
Core Balance vẫn available.
Service Token cho BFF-to-Simulator call.
Correlation ID propagation.
Dashboard fallback response contract.
Simulator journal call count và result status.
Không leak raw provider error ra Client.
Không có token trong journal output.
~~~

Script không kiểm tra:

~~~text
CRM recordStatus=I hoặc C.
CRM timeout thật.
CRM malformed JSON thật.
Core Balance unavailable.
Retry hoặc circuit breaker.
Saga hoặc Loan Application flow.
Idempotency, Outbox hoặc DLQ.
~~~

Các trường hợp CRM inactive, closed, timeout và malformed response được bảo vệ bằng adapter tests. Service integration test này dùng profile <code>CRM_UNAVAILABLE</code> để tạo một scenario end-to-end ổn định.

---

## 4. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

~~~text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. Docker Desktop đang chạy.
4. PostgreSQL và Keycloak local đã sẵn sàng.
5. simulator_db đã tồn tại và kết nối được.
6. lending-bff-gateway đang chạy.
7. external-systems-simulator đang chạy.
8. W0, W1 và W2 đã được triển khai.
9. Keycloak realm có cấu hình mới nhất.
10. Customer Token có primaryAccountRef.
11. BFF Service Token có Simulator scopes và audience phù hợp.
~~~

Các command cần có:

~~~text
curl
jq
uuidgen
awk
grep
~~~

<code>curl</code>, <code>uuidgen</code>, <code>awk</code> và <code>grep</code> có sẵn trên macOS.

Cài <code>jq</code> bằng Homebrew nếu cần:

~~~bash
brew install jq
~~~

---

## 5. Quy trình chạy thông thường

Khởi động hạ tầng local:

~~~bash
./scripts/start-local.sh
~~~

Kiểm tra hạ tầng:

~~~bash
./scripts/health-check.sh
~~~

Khởi động application:

~~~bash
./scripts/start-apps.sh
~~~

Nên chạy happy path trước:

~~~bash
./scripts/test-vs-01-happy.sh
~~~

Sau đó chạy CRM fallback:

~~~bash
./scripts/test-vs-01-crm-fallback.sh
~~~

Sau khi kiểm tra xong:

~~~bash
./scripts/stop-apps.sh
./scripts/stop-local.sh
~~~

---

## 6. Lưu ý về thay đổi trạng thái local

Script làm thay đổi trạng thái local:

~~~text
Xóa toàn bộ Simulator call journal hiện tại.
Bật fault profile CRM_UNAVAILABLE.
Gọi Dashboard API.
Reset fault profile về NONE khi script kết thúc.
~~~

Journal cũ bị xóa và không được khôi phục. Không chạy script nếu cần giữ lại journal hiện tại.

Fault profile được reset bằng cleanup trap (xử lý dọn dẹp khi script kết thúc). Nếu process bị dừng bằng <code>SIGKILL</code> hoặc máy bị tắt đột ngột, cleanup có thể không chạy.

Reset thủ công khi cần:

~~~bash
./scripts/simulator-profile.sh reset
./scripts/simulator-profile.sh show
~~~

Kết quả cần có:

~~~text
activeProfile=NONE
~~~

---

## 7. Script thực hiện những bước nào?

### 7.1. Kiểm tra <code>.env.local</code>

Nếu file không tồn tại, script dừng:

~~~text
ERROR: .env.local not found.
~~~

Có thể tạo từ file mẫu:

~~~bash
cp .env.local.example .env.local
chmod 600 .env.local
~~~

---

### 7.2. Kiểm tra command cần thiết

Script kiểm tra trực tiếp:

~~~text
curl
jq
uuidgen
~~~

Ví dụ lỗi:

~~~text
ERROR: jq is required.
~~~

Script cũng dùng <code>awk</code> và <code>grep</code>, là các command có sẵn trên macOS.

---

### 7.3. Load biến môi trường

Script load <code>.env.local</code> và dùng:

~~~text
BFF_SERVER_PORT
SIMULATOR_SERVER_PORT
~~~

Giá trị mặc định:

~~~text
BFF_SERVER_PORT=8080
SIMULATOR_SERVER_PORT=8082
~~~

URL mặc định:

~~~text
BFF        → http://127.0.0.1:8080
Simulator  → http://127.0.0.1:8082
~~~

---

### 7.4. Tạo Correlation ID

Script tạo UUID mới bằng <code>uuidgen</code> rồi chuyển thành chữ thường.

Ví dụ:

~~~text
3067b725-f8a1-4d17-bb36-6492c2cc2a7e
~~~

Correlation ID được:

~~~text
Gửi tới BFF qua X-Correlation-ID.
Truyền tới CRM và Core Balance Simulator.
Trả lại trong Dashboard response.
Dùng để tìm Simulator journal record.
~~~

---

### 7.5. Đăng ký cleanup

Script khai báo:

~~~bash
cleanup() {
  if [[ "${PROFILE_CHANGED}" == true ]]; then
    ./scripts/simulator-profile.sh reset >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT
~~~

<code>PROFILE_CHANGED</code> chỉ được đổi thành <code>true</code> sau khi set profile thành công.

Khi script kết thúc, cleanup cố đưa profile về <code>NONE</code>.

---

### 7.6. Kiểm tra health endpoint

Script kiểm tra:

~~~text
BFF /actuator/health
Simulator /actuator/health
~~~

Hai endpoint phải trả:

~~~json
{
  "status": "UP"
}
~~~

Kiểm tra thủ công:

~~~bash
curl -fsS http://127.0.0.1:8080/actuator/health | jq .
curl -fsS http://127.0.0.1:8082/actuator/health | jq .
~~~

---

### 7.7. Lấy Customer Token

Script chạy:

~~~bash
./scripts/get-token.sh customer --raw
~~~

Token được giữ trong biến shell và không được in ra terminal.

Customer Token cần có:

~~~text
sub
cifCode=CIF000001
primaryAccountRef=ACC-000001
scope chứa lending.dashboard.read
audience chứa lending-bff-gateway
~~~

---

### 7.8. Reset Simulator journal

Script chạy:

~~~bash
./scripts/simulator-journal.sh reset
~~~

Mục đích:

~~~text
Xóa journal từ scenario trước.
Giúp call count chỉ thuộc request hiện tại.
~~~

---

### 7.9. Bật CRM unavailable

Script chạy:

~~~bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
~~~

Simulator đọc active profile từ <code>simulator_db</code> khi CRM request tới.

CRM endpoint phải:

~~~text
Ghi CRM_GET.
Ghi resultStatus=UNAVAILABLE.
Trả HTTP 503.
Không trả raw provider error body.
~~~

---

### 7.10. Gọi Dashboard API

Request:

~~~http
GET /api/v1/dashboard
Authorization: Bearer <customer-token>
X-Correlation-ID: <generated-uuid>
~~~

URL mặc định:

~~~text
http://127.0.0.1:8080/api/v1/dashboard
~~~

Customer Token chỉ được gửi tới BFF. BFF dùng Service Token riêng khi gọi Simulator.

---

### 7.11. Kiểm tra Dashboard fallback response

Script dùng <code>jq</code> để kiểm tra:

~~~text
data.greeting.text = "Chào Quý khách"
data.greeting.sourceStatus = "FALLBACK"
data.account.accountId = "ACC-000001"
data.account.balanceStatus = "AVAILABLE"
data.account.availableBalance = 25000000
data.account.currency = "VND"
meta.correlationId = correlation ID của request
Không có top-level error field
~~~

Response mong đợi:

~~~json
{
  "data": {
    "greeting": {
      "text": "Chào Quý khách",
      "sourceStatus": "FALLBACK"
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
~~~

---

### 7.12. Kiểm tra raw provider error không bị leak

Script tìm các dấu hiệu:

~~~text
Customer profile is unavailable
Service Unavailable
external-systems-simulator
RestClient
HttpServerErrorException
"status": 503
~~~

Nếu tìm thấy:

~~~text
ERROR: the Dashboard response contains raw provider error data.
~~~

Client không được thấy provider HTTP status, hostname, exception class hoặc raw failure detail.

---

### 7.13. Đọc journal theo Correlation ID

Script chạy:

~~~bash
./scripts/simulator-journal.sh list \
  --correlation-id <generated-uuid>
~~~

---

### 7.14. Kiểm tra call count

Kết quả bắt buộc:

~~~text
CRM_GET=1
CORE_BALANCE_GET=1
~~~

Nếu không đúng:

~~~text
ERROR: expected CRM_GET=1 and CORE_BALANCE_GET=1.
~~~

<code>CORE_BALANCE_GET=1</code> chứng minh CRM failure không làm BFF dừng trước Core Balance.

---

### 7.15. Kiểm tra journal result status

CRM record:

~~~text
callName=CRM_GET
resultStatus=UNAVAILABLE
~~~

Core Balance record:

~~~text
callName=CORE_BALANCE_GET
resultStatus=SUCCESS
~~~

Các lỗi tương ứng:

~~~text
ERROR: CRM_GET journal result must be UNAVAILABLE.
ERROR: CORE_BALANCE_GET journal result must be SUCCESS.
~~~

---

### 7.16. Kiểm tra token không xuất hiện trong journal

Script tìm:

~~~text
Bearer <value>
Chuỗi bắt đầu bằng eyJ giống JWT
~~~

Nếu tìm thấy:

~~~text
ERROR: the Simulator journal contains token data.
~~~

Journal không được chứa Customer Token, Service Token, Authorization header hoặc client secret.

---

### 7.17. Reset fault profile khi kết thúc

Cleanup chạy:

~~~bash
./scripts/simulator-profile.sh reset
~~~

Profile cần quay về:

~~~text
NONE
~~~

Journal không bị reset lần nữa. Journal của scenario fallback vẫn còn để kiểm tra thủ công.

---

## 8. Output thành công

Khi tất cả kiểm tra pass:

~~~text
VS_01_CRM_FALLBACK_OK correlationId=<uuid> CRM_GET=1 CORE_BALANCE_GET=1
~~~

Ví dụ:

~~~text
VS_01_CRM_FALLBACK_OK correlationId=3067b725-f8a1-4d17-bb36-6492c2cc2a7e CRM_GET=1 CORE_BALANCE_GET=1
~~~

Sau đó script in Dashboard response đã format bằng <code>jq</code>.

Dòng quan trọng nhất:

~~~text
VS_01_CRM_FALLBACK_OK
~~~

Nếu không có dòng này, không nên kết luận CRM fallback đã pass.

---

## 9. Lỗi thường gặp

### 9.1. BFF hoặc Simulator chưa chạy

Kiểm tra:

~~~bash
curl -v http://127.0.0.1:8080/actuator/health
curl -v http://127.0.0.1:8082/actuator/health
~~~

Xem log:

~~~bash
tail -f .local/app-logs/lending-bff-gateway.log
tail -f .local/app-logs/external-systems-simulator.log
~~~

---

### 9.2. Không set được CRM_UNAVAILABLE

Kiểm tra:

~~~bash
./scripts/health-check.sh
./scripts/simulator-profile.sh show
~~~

Thử thủ công:

~~~bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
./scripts/simulator-profile.sh show
./scripts/simulator-profile.sh reset
~~~

---

### 9.3. Dashboard trả lỗi thay vì HTTP 200

Kiểm tra:

~~~text
CRM adapter có chuyển HTTP 503 thành CustomerProfileUnavailableException không?
DashboardService có bắt đúng CustomerProfileUnavailableException không?
Core Balance có còn available không?
Service Token có lấy được không?
~~~

Không sửa bằng cách bắt mọi <code>Exception</code> trong DashboardService.

---

### 9.4. Greeting vẫn AVAILABLE

Kiểm tra:

~~~bash
./scripts/simulator-profile.sh show
~~~

Profile phải là <code>CRM_UNAVAILABLE</code> trong lúc request chạy.

Kiểm tra CRM controller có đọc fault profile và trả HTTP 503 hay không.

---

### 9.5. Balance bị mất

Kiểm tra:

~~~text
Core Balance call có nằm ngoài CRM try/catch không?
Core Balance Simulator có đang chạy không?
Service Token có simulator.core.balance.read không?
ACC-000001 fixture có còn active không?
~~~

---

### 9.6. Core journal record không tồn tại

Nguyên nhân có thể là:

~~~text
DashboardService dừng ngay sau CRM failure.
Core call nằm trong sai try block.
Core adapter lỗi.
Core Simulator từ chối Service Token.
~~~

Không in Customer Token hoặc Service Token khi debug.

---

### 9.7. Fault profile không được reset

Reset và kiểm tra:

~~~bash
./scripts/simulator-profile.sh reset
./scripts/simulator-profile.sh show
~~~

Nếu profile vẫn không phải <code>NONE</code>, kiểm tra database và log của Simulator admin command.

---

## 10. Kiểm tra thủ công sau khi script pass

### 10.1. Kiểm tra profile

~~~bash
./scripts/simulator-profile.sh show
~~~

Kết quả:

~~~text
activeProfile=NONE
~~~

### 10.2. Kiểm tra journal

Dùng correlation ID trong success line:

~~~bash
./scripts/simulator-journal.sh list \
  --correlation-id <correlation-id>
~~~

Kết quả:

~~~text
CRM_GET
resultStatus=UNAVAILABLE

CORE_BALANCE_GET
resultStatus=SUCCESS
~~~

### 10.3. Kiểm tra BFF warning log

~~~bash
rg "CRM profile is unavailable" \
  .local/app-logs/lending-bff-gateway.log
~~~

Warning nên có:

~~~text
category=PROVIDER_HTTP_ERROR
correlationId=<same-correlation-id>
~~~

Warning không nên có token, raw provider body, customer data hoặc provider stack trace.

---

## 11. Chạy cùng happy-path test

Hai script bảo vệ hai behavior:

~~~text
test-vs-01-happy.sh
→ CRM available
→ greeting AVAILABLE
→ balance AVAILABLE

test-vs-01-crm-fallback.sh
→ CRM unavailable
→ greeting FALLBACK
→ balance AVAILABLE
~~~

Chạy:

~~~bash
./scripts/test-vs-01-happy.sh
./scripts/test-vs-01-crm-fallback.sh
~~~

Cả hai cần pass:

~~~text
VS_01_W1_HAPPY_PATH_OK
VS_01_CRM_FALLBACK_OK
~~~

Nếu fallback pass nhưng happy path fail, thay đổi W2 đã tạo regression (lỗi cũ xuất hiện lại).

---

## 12. Lưu evidence

Script không tự ghi evidence ra file.

Có thể lưu output:

~~~bash
./scripts/test-vs-01-crm-fallback.sh \
  | tee .local/test-vs-01-crm-fallback-output.txt
~~~

Evidence tối thiểu:

~~~text
Dòng VS_01_CRM_FALLBACK_OK.
Dashboard fallback response.
Correlation ID.
CRM_GET=1 và resultStatus=UNAVAILABLE.
CORE_BALANCE_GET=1 và resultStatus=SUCCESS.
Xác nhận response không có raw provider error.
Xác nhận journal không có token.
~~~

Không lưu raw Customer Token hoặc Service Token vào evidence.

---

## 13. Tóm tắt nhanh

Lệnh chạy:

~~~bash
./scripts/test-vs-01-crm-fallback.sh
~~~

Điều kiện chính:

~~~text
Local infrastructure đang chạy.
BFF đang UP.
Simulator đang UP.
Keycloak có cấu hình mới nhất.
W2 CRM fallback đã được triển khai.
~~~

Kết quả pass:

~~~text
VS_01_CRM_FALLBACK_OK
CRM_GET=1
CORE_BALANCE_GET=1
~~~

Trạng thái sau khi script kết thúc:

~~~text
Fault profile được reset về NONE.
Journal của scenario fallback vẫn còn.
~~~

Lưu ý:

~~~text
Script xóa toàn bộ journal trước khi test.
Không chạy nếu cần giữ journal hiện tại.
Script chỉ kiểm tra CRM unavailable fallback khi Core Balance vẫn available.
~~~
