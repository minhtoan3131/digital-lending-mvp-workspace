# <code>test-vs-01-generated-correlation.sh</code>

## 1. Mục đích

<code>test-vs-01-generated-correlation.sh</code> dùng để chạy service integration test (kiểm thử tích hợp giữa các service) cho hành vi tự sinh và truyền Correlation ID của VS-01.

Script cố ý gọi Dashboard mà không gửi header <code>X-Correlation-ID</code>.

Luồng thật được kiểm tra:

~~~text
Customer Token
→ Client gọi Dashboard nhưng không gửi X-Correlation-ID
→ lending-bff-gateway tự sinh một UUID
→ BFF đặt UUID vào response header X-Correlation-ID
→ BFF đặt cùng UUID vào Dashboard meta.correlationId
→ BFF truyền cùng UUID tới CRM Simulator
→ BFF truyền cùng UUID tới Core Balance Simulator
→ Simulator journal ghi cả hai call theo UUID đó
~~~

Script chứng minh:

~~~text
Thiếu X-Correlation-ID không làm request bị lỗi.
BFF tự sinh Correlation ID đúng format UUID chữ thường.
Response header và response body dùng cùng Correlation ID.
CRM_GET nhận generated Correlation ID đúng một lần.
CORE_BALANCE_GET nhận generated Correlation ID đúng một lần.
Dashboard vẫn trả greeting AVAILABLE và balance AVAILABLE.
Simulator journal không chứa Bearer Token hoặc dữ liệu giống JWT.
~~~

Script này bảo vệ phần generated-correlation của W3 trong VS-01.

---

## 2. Vị trí file

~~~text
scripts/test-vs-01-generated-correlation.sh
~~~

Chạy từ workspace root:

~~~bash
./scripts/test-vs-01-generated-correlation.sh
~~~

Script không nhận argument.

---

## 3. Phạm vi kiểm tra

Script kiểm tra:

~~~text
Customer authentication bằng token thật từ Keycloak local.
Dashboard authorization với scope lending.dashboard.read.
BFF tự sinh Correlation ID khi request không có X-Correlation-ID.
Generated ID có format UUID chữ thường.
Generated ID có trong response header.
Dashboard meta.correlationId bằng response header.
Generated ID được truyền tới CRM Simulator.
Generated ID được truyền tới Core Balance Simulator.
CRM_GET xuất hiện đúng một lần theo generated ID.
CORE_BALANCE_GET xuất hiện đúng một lần theo generated ID.
Greeting và balance đều ở trạng thái AVAILABLE.
Journal output không chứa Bearer Token hoặc chuỗi giống JWT.
~~~

Script không kiểm tra:

~~~text
Client gửi X-Correlation-ID hợp lệ và BFF reuse ID đó.
Client gửi X-Correlation-ID sai format.
CRM unavailable fallback.
Provider resultStatus cụ thể.
Toàn bộ giá trị greeting, account ID, amount và currency.
Invalid hoặc expired Customer Token.
Token thiếu scope.
Toàn bộ BFF hoặc Simulator log.
Core Balance unavailable behavior của VS-02.
Saga, Loan Application, idempotency, Outbox hoặc DLQ.
~~~

Các behavior liên quan được bảo vệ ở nơi khác:

~~~text
Client-provided Correlation ID
→ test-vs-01-happy.sh và DashboardWebIT.

Invalid/expired/missing-scope security
→ DashboardSecurityWebIT.

CRM unavailable fallback
→ test-vs-01-crm-fallback.sh.

Invalid Correlation ID được thay bằng UUID
→ CorrelationIdFilterIT.
~~~

Không nên dùng script này để tuyên bố toàn bộ security hoặc fallback matrix đã hoàn thành.

---

## 4. Điều kiện cần có trước khi chạy

Trước khi chạy, cần bảo đảm:

~~~text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. Docker Desktop đang chạy.
4. PostgreSQL và Keycloak local đã sẵn sàng.
5. simulator_db đã tồn tại và kết nối được.
6. lending-bff-gateway đang chạy.
7. external-systems-simulator đang chạy.
8. W0, W1, W2 và phần generated-correlation của W3 đã hoàn thành.
9. Keycloak realm có Customer fixture mới nhất.
10. Customer Token có cifCode, primaryAccountRef và scope cần thiết.
11. BFF Service Token có Simulator audience và scopes phù hợp.
12. CRM và Core Balance fixture đang available.
~~~

Các command script sử dụng:

~~~text
curl
jq
mktemp
tr
awk
tail
grep
rm
~~~

Script kiểm tra trực tiếp <code>curl</code> và <code>jq</code>. Các command còn lại có sẵn theo mặc định trên macOS.

Cài <code>jq</code> nếu cần:

~~~bash
brew install jq
~~~

Kiểm tra quyền execute:

~~~bash
ls -l scripts/test-vs-01-generated-correlation.sh
~~~

Nếu chưa có quyền:

~~~bash
chmod +x scripts/test-vs-01-generated-correlation.sh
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

Chạy generated-correlation test:

~~~bash
./scripts/test-vs-01-generated-correlation.sh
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
Reset Simulator fault profile về NONE.
Xóa toàn bộ Simulator call journal hiện tại.
Gọi CRM và Core Balance qua Dashboard flow.
Tạo một file tạm để giữ HTTP response headers.
Xóa file tạm khi script kết thúc.
~~~

### 6.1. Journal cũ bị xóa

Script chạy:

~~~bash
./scripts/simulator-journal.sh reset
~~~

Journal trước đó bị xóa và không được khôi phục. Không chạy script nếu cần giữ journal hiện tại làm evidence hoặc debug.

### 6.2. Fault profile cũ không được khôi phục

Script chạy:

~~~bash
./scripts/simulator-profile.sh reset
~~~

Nếu trước đó đang bật <code>CRM_UNAVAILABLE</code> hoặc profile khác, profile đó bị thay bằng <code>NONE</code> và không tự khôi phục sau test.

Trạng thái mong đợi sau khi script kết thúc:

~~~text
activeProfile=NONE
~~~

### 6.3. File header tạm

Script tạo file bằng <code>mktemp</code> rồi đăng ký cleanup trap (xử lý dọn dẹp khi shell kết thúc).

File tạm chứa response headers, không chứa Customer Token vì token nằm trong request header.

Nếu process bị <code>SIGKILL</code> hoặc máy tắt đột ngột, cleanup có thể không chạy.

---

## 7. Script thực hiện những bước nào?

### 7.1. Bật chế độ shell an toàn

~~~bash
set -euo pipefail
~~~

Ý nghĩa:

~~~text
-e        → dừng khi command thất bại.
-u        → dừng khi dùng biến chưa khai báo.
pipefail  → pipeline fail nếu một command bên trong fail.
~~~

Nhờ đó script không in success line sau một lỗi quan trọng.

---

### 7.2. Xác định workspace root

~~~bash
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
~~~

Script dùng thư mục này để:

~~~text
Tìm .env.local.
Chuyển về workspace root.
Gọi các helper scripts bằng đường dẫn ổn định.
~~~

---

### 7.3. Kiểm tra <code>.env.local</code>

Nếu file không tồn tại:

~~~text
ERROR: .env.local not found.
~~~

Có thể tạo từ file mẫu:

~~~bash
cp .env.local.example .env.local
chmod 600 .env.local
~~~

Không commit <code>.env.local</code> vì file có thể chứa password hoặc client secret local.

---

### 7.4. Kiểm tra command bắt buộc

Script kiểm tra trực tiếp:

~~~text
curl
jq
~~~

Ví dụ:

~~~text
ERROR: jq is required.
~~~

<code>curl</code> gọi health endpoint và Dashboard API. <code>jq</code> kiểm tra JSON và format response.

---

### 7.5. Load biến môi trường

~~~bash
set -a
source "${ENV_FILE}"
set +a
~~~

Script dùng:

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

### 7.6. Tạo file tạm cho response headers

~~~bash
RESPONSE_HEADERS="$(mktemp "${TMPDIR:-/tmp}/vs-01-correlation.XXXXXX")"
~~~

<code>mktemp</code> tránh filename trùng khi hai process chạy gần nhau.

Trên macOS, <code>TMPDIR</code> thường trỏ tới temporary directory riêng của user. Nếu không có, script dùng <code>/tmp</code>.

---

### 7.7. Đăng ký cleanup

~~~bash
cleanup() {
  rm -f "${RESPONSE_HEADERS}"
}
trap cleanup EXIT
~~~

Cleanup chỉ xóa file header tạm. Nó không reset journal lần nữa và không khôi phục fault profile cũ.

---

### 7.8. Kiểm tra health endpoint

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

Các option <code>-fsS</code> làm <code>curl</code> dừng ở HTTP 4xx/5xx, ẩn progress meter nhưng vẫn in lỗi.

---

### 7.9. Lấy Customer Token

~~~bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
~~~

Token được giữ trong biến shell và không được in ra terminal.

Token cần có:

~~~text
sub
cifCode=CIF000001
primaryAccountRef=ACC-000001
scope chứa lending.dashboard.read
audience chứa lending-bff-gateway
token chưa hết hạn
~~~

---

### 7.10. Reset fault profile

~~~bash
./scripts/simulator-profile.sh reset
~~~

Mục đích:

~~~text
Đưa Simulator về happy behavior ổn định.
CRM trả active customer record.
Core Balance trả active VND balance.
Không để fault profile trước đó làm sai correlation test.
~~~

Generated-correlation test không nhằm kiểm tra fallback, nên profile phải là <code>NONE</code>.

---

### 7.11. Reset Simulator journal

~~~bash
./scripts/simulator-journal.sh reset
~~~

Mục đích:

~~~text
Xóa call của scenario trước.
Call count chỉ phản ánh request hiện tại.
Journal theo generated ID dễ đọc và lưu evidence.
~~~

---

### 7.12. Gọi Dashboard không có Correlation ID

Request tương đương:

~~~http
GET /api/v1/dashboard
Authorization: Bearer <customer-token>
~~~

Request cố ý không có:

~~~http
X-Correlation-ID: ...
~~~

Đoạn gọi thật:

~~~bash
DASHBOARD_RESPONSE="$(curl -fsS \
  -D "${RESPONSE_HEADERS}" \
  -H "Authorization: Bearer ${CUSTOMER_TOKEN}" \
  "${BFF_BASE_URL}/api/v1/dashboard")"
~~~

<code>-D</code> ghi response headers vào file tạm. Response body được giữ riêng trong <code>DASHBOARD_RESPONSE</code>.

Customer Token chỉ gửi tới BFF. BFF phải dùng Service Token riêng khi gọi Simulator.

---

### 7.13. BFF sinh và truyền ID như thế nào?

Flow mong đợi:

~~~text
Request không có X-Correlation-ID
→ CorrelationIdFilter sinh UUID.randomUUID()
→ đặt ID vào request attribute
→ đặt ID vào response header
→ đặt ID vào MDC
→ CustomerRequestContextFactory đưa ID vào RequestContext
→ DashboardService truyền ID tới hai output ports
→ outbound adapters gửi X-Correlation-ID tới Simulator
~~~

Script không gọi trực tiếp private method hay verify implementation detail. Nó quan sát response và journal thật.

---

### 7.14. Lấy ID từ response header

~~~bash
GENERATED_CORRELATION_ID="$(
  tr -d '\r' <"${RESPONSE_HEADERS}" \
    | awk -F': ' 'tolower($1) == "x-correlation-id" { print $2 }' \
    | tail -n 1
)"
~~~

Vai trò của từng command:

~~~text
tr -d '\r'
→ xóa carriage return trong HTTP line ending.

awk -F': '
→ tách header name và value.

tolower($1)
→ so sánh header name không phân biệt hoa/thường.

tail -n 1
→ lấy X-Correlation-ID cuối cùng nếu có nhiều header block.
~~~

---

### 7.15. Kiểm tra UUID format

Generated ID phải khớp:

~~~text
^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$
~~~

Ví dụ hợp lệ:

~~~text
3067b725-f8a1-4d17-bb36-6492c2cc2a7e
~~~

Script yêu cầu chữ thường vì BFF trả canonical UUID string từ Java.

Nếu thiếu header hoặc format sai:

~~~text
ERROR: BFF did not return a generated UUID correlation ID.
~~~

---

### 7.16. Kiểm tra Dashboard response

Script assert:

~~~text
data.greeting.sourceStatus = AVAILABLE
data.account.balanceStatus = AVAILABLE
meta.correlationId = generated ID lấy từ response header
~~~

Điểm quan trọng:

~~~text
response header X-Correlation-ID
= response body meta.correlationId
~~~

Response điển hình:

~~~json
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
~~~

Script chỉ assert hai source status và Correlation ID. Full Dashboard values được kiểm tra bởi happy-path script.

---

### 7.17. Đọc journal theo generated ID

~~~bash
./scripts/simulator-journal.sh list \
  --correlation-id "${GENERATED_CORRELATION_ID}"
~~~

Đây là bằng chứng generated ID đã đi ra khỏi BFF và tới Simulator.

Nếu BFF chỉ trả ID cho Client nhưng không gửi xuống adapters, journal filter sẽ không có đủ hai provider calls.

---

### 7.18. Kiểm tra call count

Script đếm:

~~~text
CRM_GET
CORE_BALANCE_GET
~~~

Kết quả bắt buộc:

~~~text
CRM_GET=1
CORE_BALANCE_GET=1
~~~

Nếu không đúng:

~~~text
ERROR: generated correlation ID did not reach both providers.
~~~

Script không kiểm tra thứ tự call và không phụ thuộc việc BFF gọi tuần tự hay song song.

Script cũng không assert <code>resultStatus</code>; đó không phải mục tiêu chính của scenario này.

---

### 7.19. Kiểm tra token không có trong journal

Script tìm:

~~~text
Bearer <value>
Chuỗi bắt đầu bằng eyJ giống JWT
~~~

Nếu tìm thấy:

~~~text
ERROR: the Simulator journal contains token data.
~~~

Journal không được chứa Customer Token, Service Token hoặc Authorization header value.

Phạm vi kiểm tra chỉ là journal output đã lọc theo generated ID; script không quét toàn bộ log hoặc database.

---

### 7.20. In kết quả

Khi mọi assertion pass:

~~~text
VS_01_GENERATED_CORRELATION_OK correlationId=<uuid> CRM_GET=1 CORE_BALANCE_GET=1
~~~

Sau đó script in Dashboard response đã format bằng <code>jq</code>.

Không có success line thì không nên kết luận scenario đã pass.

---

## 8. Output thành công

Ví dụ:

~~~text
VS_01_GENERATED_CORRELATION_OK correlationId=3067b725-f8a1-4d17-bb36-6492c2cc2a7e CRM_GET=1 CORE_BALANCE_GET=1
~~~

Ý nghĩa:

~~~text
correlationId=<uuid>
→ ID do BFF sinh vì Client không cung cấp.

CRM_GET=1
→ journal có đúng một CRM call mang ID đó.

CORE_BALANCE_GET=1
→ journal có đúng một Core Balance call mang ID đó.
~~~

Dòng quan trọng nhất:

~~~text
VS_01_GENERATED_CORRELATION_OK
~~~

---

## 9. Lỗi thường gặp

### 9.1. BFF hoặc Simulator chưa chạy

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

### 9.2. Không lấy được Customer Token

Kiểm tra không in token:

~~~bash
./scripts/get-token.sh customer --raw >/dev/null
~~~

Xác nhận Keycloak đã UP, realm đã seed, credential local đúng và Customer client hoạt động.

---

### 9.3. Dashboard trả 401 hoặc 403

401 thường liên quan token invalid, expired, sai issuer/audience hoặc thiếu claim.

403 thường liên quan thiếu scope <code>lending.dashboard.read</code>.

Chạy security test:

~~~bash
cd lending-bff-gateway
./mvnw -Dit.test=DashboardSecurityWebIT verify
~~~

Không sửa bằng cách bỏ authentication hoặc permit Dashboard endpoint.

---

### 9.4. Không có generated UUID header

Lỗi:

~~~text
ERROR: BFF did not return a generated UUID correlation ID.
~~~

Kiểm tra:

~~~text
CorrelationIdFilter có được đăng ký không?
Filter có chạy trước Spring Security không?
Filter có đặt response header không?
Header name có đúng X-Correlation-ID không?
~~~

Khi kiểm tra thủ công, không gửi <code>X-Correlation-ID</code>, nếu không bạn đang test reuse chứ không phải generate.

---

### 9.5. Header và <code>meta.correlationId</code> khác nhau

Kiểm tra flow:

~~~text
CorrelationIdFilter đặt request attribute.
CustomerRequestContextFactory đọc attribute đó.
DashboardService giữ RequestContext.correlationId.
DashboardResponse map DashboardResult.correlationId.
~~~

Không để Controller hoặc application tự sinh thêm UUID trong normal flow.

---

### 9.6. Greeting hoặc balance không AVAILABLE

Kiểm tra:

~~~bash
./scripts/simulator-profile.sh show
~~~

Kết quả cần là:

~~~text
activeProfile=NONE
~~~

Nếu greeting fallback, kiểm tra CRM fixture và adapter. Nếu balance lỗi, kiểm tra Core fixture, Service Token scope và Core adapter.

---

### 9.7. Journal thiếu CRM hoặc Core call

Nguyên nhân có thể:

~~~text
BFF không gọi provider.
Outbound adapter không gắn generated X-Correlation-ID.
Simulator không ghi journal.
Service Token bị từ chối.
Journal đang được lọc bằng ID khác response header.
~~~

Kiểm tra adapters có dùng đúng argument <code>correlationId</code> khi tạo outbound header.

---

### 9.8. Call count lớn hơn một

Kiểm tra:

~~~text
BFF có retry ngoài thiết kế không?
Request có bị gọi nhiều lần không?
Journal reset có thành công không?
Có process khác đang chạy cùng scenario không?
~~~

Script yêu cầu đúng một call cho mỗi provider.

---

### 9.9. Journal chứa token

Đây là security failure, không phải warning có thể bỏ qua.

Kiểm tra:

~~~text
Journal writer/sanitizer.
Provider controller có ghi Authorization header không.
Exception detail có chứa raw request headers không.
Service Token có bị đưa vào journal detail không.
~~~

Không làm yếu pattern test nếu journal thật sự chứa token.

---

### 9.10. File tạm còn sót

Liệt kê trước khi xóa:

~~~bash
find "${TMPDIR:-/tmp}" -maxdepth 1 \
  -name 'vs-01-correlation.*' -print
~~~

File có thể còn nếu process trước bị kill mạnh. Không dùng lệnh xóa wildcard trước khi xem danh sách.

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

Dùng ID trên success line:

~~~bash
./scripts/simulator-journal.sh list \
  --correlation-id <generated-correlation-id>
~~~

Kết quả cần có:

~~~text
CRM_GET
correlationId=<generated-correlation-id>

CORE_BALANCE_GET
correlationId=<generated-correlation-id>
~~~

Vì profile là <code>NONE</code>, result status thông thường là <code>SUCCESS</code>. Tuy nhiên script hiện không assert field này.

### 10.3. Kiểm tra BFF log

~~~bash
rg "<generated-correlation-id>" \
  .local/app-logs/lending-bff-gateway.log
~~~

Log không nên chứa token, Authorization header value, password hoặc client secret.

Script không tự quét BFF log; đây là bước bổ sung thủ công.

---

## 11. Chạy cùng các VS-01 scripts khác

~~~text
test-vs-01-happy.sh
→ Client gửi Correlation ID.
→ BFF reuse ID.
→ CRM và Core available.

test-vs-01-crm-fallback.sh
→ CRM unavailable.
→ Greeting fallback nhưng Core vẫn available.

test-vs-01-generated-correlation.sh
→ Client không gửi Correlation ID.
→ BFF tự sinh ID.
→ ID đi tới response và journal.
~~~

Chạy:

~~~bash
./scripts/test-vs-01-happy.sh
./scripts/test-vs-01-crm-fallback.sh
./scripts/test-vs-01-generated-correlation.sh
~~~

Cần thấy:

~~~text
VS_01_W1_HAPPY_PATH_OK
VS_01_CRM_FALLBACK_OK
VS_01_GENERATED_CORRELATION_OK
~~~

Mỗi script reset journal. Sau khi chạy cả ba, journal chỉ còn scenario cuối cùng.

---

## 12. Quan hệ với automated tests

~~~text
CorrelationIdFilterIT
→ reuse ID hợp lệ, generate ID bị thiếu, thay ID sai format.

DashboardWebIT
→ response header và meta dùng cùng ID.

DashboardSecurityWebIT
→ security rejection đúng và không gọi providers.

test-vs-01-generated-correlation.sh
→ generated ID đi qua network tới Simulator journal.
~~~

Chạy focused tests:

~~~bash
cd lending-bff-gateway
./mvnw -Dit.test=CorrelationIdFilterIT,DashboardWebIT,DashboardSecurityWebIT verify
~~~

Sau đó:

~~~bash
./mvnw verify
~~~

---

## 13. Lưu evidence

Script không tự ghi evidence vào repository.

Có thể lưu output local:

~~~bash
./scripts/test-vs-01-generated-correlation.sh \
  | tee .local/test-vs-01-generated-correlation-output.txt
~~~

Lưu journal theo ID trên success line:

~~~bash
./scripts/simulator-journal.sh list \
  --correlation-id <generated-correlation-id> \
  | tee .local/test-vs-01-generated-correlation-journal.txt
~~~

Evidence tối thiểu:

~~~text
Dòng VS_01_GENERATED_CORRELATION_OK.
Generated Correlation ID.
Dashboard response có meta.correlationId bằng generated ID.
CRM_GET=1 theo generated ID.
CORE_BALANCE_GET=1 theo generated ID.
Xác nhận journal output không có token.
~~~

Không lưu:

~~~text
Raw Customer Token.
Raw Service Token.
Authorization header value.
Client secret hoặc password.
~~~

Không dùng <code>set -x</code> vì shell trace có thể in command chứa Customer Token.

---

## 14. Tóm tắt nhanh

Lệnh chạy:

~~~bash
./scripts/test-vs-01-generated-correlation.sh
~~~

Điểm đặc biệt của request:

~~~text
Có Authorization: Bearer <customer-token>.
Không có X-Correlation-ID.
~~~

Kết quả pass:

~~~text
VS_01_GENERATED_CORRELATION_OK
correlationId=<generated-uuid>
CRM_GET=1
CORE_BALANCE_GET=1
~~~

Trạng thái sau khi chạy:

~~~text
Fault profile là NONE.
Journal cũ đã bị xóa.
Journal của generated-correlation scenario vẫn còn.
File response-header tạm đã được xóa.
~~~

Lưu ý:

~~~text
Script reset journal và fault profile trước khi test.
Script không khôi phục fault profile cũ.
Script chỉ kiểm tra generated Correlation ID, không kiểm tra toàn bộ security matrix.
Script không assert provider resultStatus hoặc toàn bộ Dashboard values.
Không có success line thì không kết luận scenario đã pass.
~~~
