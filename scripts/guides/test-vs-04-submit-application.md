# test-vs-04-submit-application.sh

## 1. Mục đích

<code>test-vs-04-submit-application.sh</code> là service integration test
(kiểm thử tích hợp giữa các service) cho luồng nộp hồ sơ vay.

Script gọi public API của BFF như một Client thật, sau đó để hệ thống tự đi qua:

~~~text
Customer Token
→ lending-bff-gateway
→ BFF lấy Service Token
→ lending-saga-orchestrator qua HTTP thật
→ Saga transaction
→ PostgreSQL saga_db
→ public response
~~~

Script không gọi trực tiếp Java service, không thay Saga bằng mock và không
ghi dữ liệu bằng repository test. Vì vậy, kết quả kiểm tra bao phủ cả security,
HTTP serialization, trusted customer context, application logic và persistence.

## 2. Những hành vi được kiểm tra

Script chạy năm request liên quan:

1. Original submit:
    - dùng một idempotency key mới;
    - nhận HTTP 202;
    - tạo một hồ sơ mới và stable replay snapshot.
2. Replay:
    - dùng lại cùng key và cùng payload;
    - nhận lại đúng acceptance ban đầu;
    - có replay marker bằng <code>true</code>;
    - không tạo hoặc sửa durable state.
3. Payload conflict:
    - dùng lại cùng key nhưng đổi requested amount;
    - nhận HTTP 409 <code>IDEMPOTENCY_PAYLOAD_CONFLICT</code>;
    - không sửa winner state.
4. Validation rejection:
    - gửi request hợp lệ nhưng thiếu <code>X-Idempotency-Key</code>;
    - nhận HTTP 400 trước khi Saga tạo dữ liệu.
5. Security rejection:
    - gửi request nhưng không có Customer Token;
    - nhận HTTP 401 trước khi Saga tạo dữ liệu.

Sau các request trên, script còn kiểm tra:

- Customer subject và CIF lưu trong Saga khớp claim của JWT đã xác thực.
- Application có trạng thái ban đầu <code>PENDING_EVALUATION</code>.
- <code>approvedAmount</code> chưa có và <code>contractSigned=false</code>.
- Document reference có đúng document ID, document type và application FK.
- Idempotency record ở trạng thái <code>COMPLETED</code>.
- Resource ID và response snapshot trỏ đúng application.
- Request hash khớp oracle SHA-256 độc lập.
- Không có provider call trong Simulator journal.
- Không có financial table/state ngoài phạm vi VS-04.
- BFF và Saga log không chứa token hoặc raw submit business data.

## 3. Vị trí file và cách chạy

File script:

~~~text
scripts/test-vs-04-submit-application.sh
~~~

Luôn chạy từ workspace root:

~~~bash
./scripts/test-vs-04-submit-application.sh
~~~

Không chạy bằng cách <code>cd scripts</code> rồi gọi file vì các đường dẫn local
environment, Maven Wrapper và evidence được tính từ workspace root.

## 4. Điều kiện cần có trước khi chạy

### 4.1. Local environment

File sau phải tồn tại:

~~~text
.env.local
~~~

Nếu chưa có:

~~~bash
cp .env.local.example .env.local
chmod 600 .env.local
~~~

Kiểm tra lại local password và client secret cho khớp Keycloak realm đang chạy.
Không commit <code>.env.local</code>.

### 4.2. Hạ tầng và application

Các thành phần sau phải sẵn sàng:

~~~text
PostgreSQL
Redis
Keycloak
lending-bff-gateway
lending-saga-orchestrator
external-systems-simulator
~~~

Khởi động bằng script chuẩn:

~~~bash
./scripts/start-local.sh
./scripts/health-check.sh
./scripts/start-apps.sh
~~~

<code>start-apps.sh</code> tạo hai log cần cho no-leak scan:

~~~text
.local/app-logs/lending-bff-gateway.log
.local/app-logs/lending-saga-orchestrator.log
~~~

Nếu tự chạy application bằng IntelliJ, business flow có thể hoạt động nhưng
script sẽ dừng vì không tìm thấy hai file log chuẩn.

### 4.3. Security configuration

Customer Token phải có:

~~~text
audience: lending-bff-gateway
scope: lending.application.submit
claims: sub, cifCode, primaryAccountRef
~~~

BFF Service Token dùng để gọi Saga phải có:

~~~text
audience: lending-saga-orchestrator
azp: lending-bff-gateway
scope: lending.saga.invoke
~~~

Script chỉ tự lấy Customer Token. BFF phải tự lấy và cache Service Token theo
runtime configuration; không truyền Service Token từ terminal vào public API.

### 4.4. Công cụ command line

Các command sau phải tồn tại:

~~~text
curl
jq
uuidgen
awk
grep
shasum
docker
git
~~~

Trên macOS, có thể cài <code>jq</code> bằng:

~~~bash
brew install jq
~~~

Docker Desktop phải đang chạy vì script query <code>saga_db</code> qua
PostgreSQL container.

## 5. Chọn document ID

### 5.1. Cách ưu tiên: dùng kết quả VS-03

Nếu đã chạy document upload của VS-03:

~~~bash
DOCUMENT_ID="$(
  jq -r '.data.documentId' \
    evidence/VS-03-document-upload/upload-response.json
)"

test -n "${DOCUMENT_ID}"
~~~

Chạy VS-04 với ID đó:

~~~bash
VS04_DOCUMENT_ID="${DOCUMENT_ID}" \
  ./scripts/test-vs-04-submit-application.sh
~~~

Evidence sẽ ghi:

~~~text
documentSource=provided-vs03-reference
documentVerificationBySubmit=not-performed
~~~

Điều này cho biết ID có nguồn từ VS-03, nhưng submit vẫn chỉ coi nó là opaque
reference (tham chiếu không diễn giải nội dung).

### 5.2. Cách fallback: dùng opaque fixture

Nếu chưa có kết quả VS-03:

~~~bash
./scripts/test-vs-04-submit-application.sh
~~~

Script dùng:

~~~text
DMS-OBJ-VS04-OPAQUE-001
~~~

Evidence sẽ ghi:

~~~text
documentSource=opaque-reference-fixture
documentVerificationBySubmit=not-performed
~~~

Không được dùng kết quả này để kết luận document thật sự tồn tại trong DMS,
thuộc đúng customer hoặc có đúng binary content. Những việc đó không thuộc
contract của FUN-005.

## 6. Chạy không lưu evidence

Nên chạy một lượt trước khi thu evidence:

~~~bash
./scripts/test-vs-04-submit-application.sh
~~~

Lượt chạy này vẫn tạo một application thật trong local <code>saga_db</code>,
nhưng các response và metadata chỉ nằm trong thư mục tạm rồi được xóa khi
script kết thúc.

Nếu thành công, terminal có đủ sáu marker:

~~~text
VS_04_ORIGINAL_OK
VS_04_REPLAY_OK
VS_04_CONFLICT_OK
VS_04_VALIDATION_OK
VS_04_SECURITY_OK
VS_04_ABSENCE_OK
~~~

Nếu thiếu một marker hoặc script trả exit code khác 0, không được coi lượt chạy
đó là thành công.

## 7. Chạy và lưu evidence

Tạo thư mục evidence:

~~~bash
mkdir -p evidence/VS-04-submit-application
~~~

Chạy với document ID từ VS-03:

~~~bash
VS04_EVIDENCE_DIR="evidence/VS-04-submit-application" \
VS04_DOCUMENT_ID="${DOCUMENT_ID}" \
  ./scripts/test-vs-04-submit-application.sh \
  2>&1 \
  | tee evidence/VS-04-submit-application/service-integration-run.txt
~~~

Ngay sau pipeline, kiểm tra exit code của script:

~~~bash
test "${PIPESTATUS[0]}" -eq 0
~~~

<code>PIPESTATUS[0]</code> là exit code của script, còn exit code cuối pipeline
có thể chỉ thuộc <code>tee</code>. Nếu script fail nhưng <code>tee</code> vẫn
ghi file thành công, chỉ nhìn exit code cuối có thể tạo evidence xanh giả.

Nếu dùng opaque fixture:

~~~bash
VS04_EVIDENCE_DIR="evidence/VS-04-submit-application" \
  ./scripts/test-vs-04-submit-application.sh \
  2>&1 \
  | tee evidence/VS-04-submit-application/service-integration-run.txt

test "${PIPESTATUS[0]}" -eq 0
~~~

## 8. Script thực hiện những bước nào?

### 8.1. Kiểm tra môi trường

Script kiểm tra:

- <code>.env.local</code>;
- các command bắt buộc;
- BFF, Saga và Simulator health đều <code>UP</code>;
- document ID có định dạng an toàn;
- các UUID do <code>uuidgen</code> tạo là canonical UUID v4.

Script dừng sớm nếu environment chưa sẵn sàng để tránh tạo evidence nửa vời.

### 8.2. Tạo request identity độc lập

Mỗi lượt chạy tạo:

- một idempotency key cho original/replay/conflict;
- một unused key cho security rejection;
- năm correlation ID riêng.

Correlation ID khác nhau giúp phân biệt từng request và kiểm tra replay không
trả lại correlation của request cũ.

### 8.3. Lấy và đọc Customer Token an toàn

Script chạy:

~~~bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
~~~

Token chỉ tồn tại trong biến shell. Script giải mã <code>sub</code> và
<code>cifCode</code> để tạo expected identity, nhưng không:

- in token;
- ghi token vào evidence;
- ghi raw subject hoặc CIF vào evidence.

Evidence chỉ lưu:

~~~text
trustedSubjectMatched=true
trustedCifMatched=true
~~~

### 8.4. Tạo request và fingerprint oracle

Request JSON được tạo trong thư mục tạm bằng <code>jq</code>. Script không copy
raw request vào evidence vì request chứa loan purpose, settlement account và
document list.

Fingerprint oracle được tính độc lập:

~~~text
canonical JSON version 1 do jq tạo
→ compact UTF-8 bytes
→ SHA-256 bằng shasum
→ expectedRequestHash
~~~

Script không gọi production <code>SubmitApplicationFingerprint</code> để tránh
trường hợp implementation và test cùng sai một cách giống nhau.

### 8.5. Ghi nhận database baseline

Trước original request, script lấy count của:

~~~text
loan_application
loan_document_reference
idempotency_record
~~~

Script không truncate các bảng. Original phải làm mỗi count tăng đúng một;
replay và các rejection phải giữ count không đổi.

Không chạy đồng thời một test khác đang ghi cùng <code>saga_db</code> vì global
count có thể thay đổi ngoài scenario hiện tại.

### 8.6. Kiểm tra original submit

Script kiểm tra:

- HTTP 202;
- exact public JSON shape;
- <code>applicationStatus=PENDING_EVALUATION</code>;
- <code>meta.idempotencyReplayed=false</code>;
- <code>X-Idempotency-Replayed=false</code>;
- <code>X-Correlation-ID</code> đúng request hiện tại;
- <code>Location</code> trỏ đúng application ID;
- public response không có subject, CIF, hash hoặc snapshot.

Sau đó script query PostgreSQL và đối chiếu response với durable graph.

### 8.7. Kiểm tra durable graph

Database assertion bảo vệ:

~~~text
public loanApplicationId
    = loan_application.id
    = loan_document_reference.loan_application_id
    = idempotency_record.resource_id
    = response_snapshot.loanApplicationId
~~~

Ngoài quan hệ ID, script còn kiểm tra:

- trusted subject/CIF match;
- amount, term, product, currency và initial state;
- đúng một document ID/type;
- request hash và fingerprint version;
- idempotency status/resource type;
- snapshot schema, result type, status và submitted time.

### 8.8. Kiểm tra replay

Replay dùng cùng Customer Token, key và payload, nhưng correlation ID mới.

Expected:

- HTTP 202;
- data object bằng original;
- Location bằng original;
- replay header và body cùng bằng <code>true</code>;
- meta correlation bằng replay correlation;
- database signature bằng nguyên bản sau original.

### 8.9. Kiểm tra payload conflict

Conflict giữ key nhưng đổi amount từ 50 triệu thành 60 triệu.

Expected:

- HTTP 409;
- code <code>IDEMPOTENCY_PAYLOAD_CONFLICT</code>;
- <code>retryable=false</code>;
- correlation ID được giữ;
- database signature của winner không đổi.

### 8.10. Kiểm tra validation và security

Validation request cố ý thiếu <code>X-Idempotency-Key</code>, phải trả:

~~~text
HTTP 400
IDEMPOTENCY_KEY_REQUIRED
retryable=false
~~~

Security request cố ý thiếu Authorization, phải trả:

~~~text
HTTP 401
UNAUTHORIZED
retryable=false
~~~

Sau hai request, cả ba business table không được tăng count.

### 8.11. Kiểm tra không có side effect ngoài phạm vi

Simulator journal được reset trước scenario. Mọi correlation ID phải có:

~~~text
providerCallCount=0
~~~

Script cũng kiểm tra chưa có bảng financial state như:

~~~text
disbursement_transaction
outbox_event
outbox_message
~~~

Đây là assertion theo phạm vi VS-04 hiện tại. Khi slice sau bổ sung các bảng
này, test cần chuyển sang kiểm tra không có row liên quan thay vì yêu cầu table
không tồn tại.

### 8.12. Kiểm tra correlation và no-leak

Saga ghi safe log cho payload conflict. Script tìm conflict correlation ID
trong log Saga để chứng minh BFF đã truyền correlation qua HTTP boundary.

Script fail nếu BFF hoặc Saga log chứa:

- nguyên Customer Token;
- chuỗi giống Bearer/JWT;
- raw loan purpose;
- settlement account;
- document reference của request.

Application log đầy đủ không được copy vào evidence.

## 9. Các file evidence được sinh

Khi có <code>VS04_EVIDENCE_DIR</code>, script sinh:

### 9.1. Request metadata

<code>request-metadata.txt</code> chứa:

- test-only idempotency key;
- năm correlation ID;
- document reference và nguồn;
- independent expected hash;
- ghi chú submit không xác minh DMS.

File không chứa token, subject, CIF, purpose, account hoặc raw request.

### 9.2. Public response và header

~~~text
original-response.json
original-headers.txt
replay-response.json
replay-headers.txt
conflict-response.json
conflict-headers.txt
validation-response.json
security-response.json
~~~

Header evidence không chứa request Authorization header.

### 9.3. Durable và absence evidence

<code>database-state.txt</code> chứa selected safe state, count trước/sau,
hash, snapshot và các boolean identity match.

<code>absence-checks.txt</code> chứa provider count, financial-state result,
correlation result và no-leak result.

<code>automated-test-metadata.txt</code> chứa commit SHA, runtime profile,
PostgreSQL version và service base URL.

## 10. State bị thay đổi

Script thay đổi local state có chủ đích:

- reset Simulator journal;
- tạo một loan application;
- tạo một loan document reference;
- tạo một COMPLETED idempotency record.

Replay, conflict, validation và security request không được tạo thêm state.

Script không tự xóa application thành công vì VS-04 chưa có delete capability.
Mỗi lượt chạy dùng key mới nên không xung đột với lượt trước.

Không chạy script ở production hoặc shared environment.

## 11. Script chứng minh

- Customer gọi public BFF bằng JWT thật.
- BFF gọi Saga qua HTTP thật bằng trusted Service Token.
- Trusted customer identity đi tới đúng Saga durable state.
- Original submit tạo một atomic durable graph.
- Public response, resource link và snapshot truy vết được với nhau.
- Fingerprint version 1 khớp oracle độc lập.
- Same key/same payload tạo stable replay.
- Same key/different payload tạo safe conflict.
- Validation/security rejection không tạo business state.
- Submit không gọi provider.
- Correlation ID đi qua BFF tới Saga.
- Evidence và application log không lộ dữ liệu đã kiểm tra.

## 12. Script không chứng minh

- DMS document tồn tại, thuộc đúng customer hoặc có đúng binary.
- Underwriting/credit evaluation đã chạy.
- Application được approve hoặc disburse.
- High-load performance với hàng trăm request đồng thời.
- Multi-instance race; concurrency được kiểm tra riêng trong Saga integration test.
- Network failure xảy ra đúng sau Saga commit.
- Recovery của PROCESSING record; nội dung đó thuộc slice sau.
- Production monitoring, audit schema hoặc retention policy.

## 13. Xử lý lỗi thường gặp

### 13.1. BFF trả 401 hoặc 403

Kiểm tra Customer Token audience, scope và required claims. Nếu realm đã chạy
từ trước khi cập nhật import file, có thể cần reset local Keycloak state theo
hướng dẫn của dự án.

### 13.2. BFF trả 503

Kiểm tra:

- Saga health;
- <code>BFF_TO_SAGA_BASE_URL</code>;
- BFF service client ID/secret;
- Saga audience;
- trusted BFF <code>azp</code>;
- scope <code>lending.saga.invoke</code>.

Tra log theo correlation ID. Không in hoặc copy token.

### 13.3. Script báo hash không khớp

Kiểm tra canonical field order, normalized business value, document ID/type và
fingerprint version. Không lấy hash trong database rồi sửa expected theo nó.

### 13.4. Script báo count không khớp

Bảo đảm không có test hoặc request khác đang ghi cùng <code>saga_db</code>.
Kiểm tra original có tạo nhiều document ngoài fixture hay không.

### 13.5. Không tìm thấy log chuẩn

Dừng application đang chạy thủ công rồi dùng:

~~~bash
./scripts/stop-apps.sh
./scripts/start-apps.sh
~~~

Script cần log dưới <code>.local/app-logs</code> để thực hiện no-leak scan.

## 14. Dừng môi trường

Sau khi hoàn thành:

~~~bash
./scripts/stop-apps.sh
./scripts/stop-local.sh
~~~

Không xóa evidence đã thu. Không commit <code>.env.local</code>,
<code>.local/app-logs</code> hoặc database volume.
