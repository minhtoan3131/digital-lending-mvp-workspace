# test-vs-05-underwriting.sh

## 1. Mục đích

Script chạy bốn underwriting scenario qua BFF, Saga, PostgreSQL, Keycloak và
Simulator thật. Nó kiểm tra public submit contract, terminal database state,
ordered provider journal, correlation ID, stable operation ID và absence rules.

## 2. Scenario được chạy

| Scenario | Simulator profile | Expected result | Expected calls |
| --- | --- | --- | --- |
| Approve | baseline | APPROVED, 50000000 | AML, CIC, eKYC, Rule |
| FUN-006 | AML_HARD_HIT | REJECTED | AML |
| FUN-007 | CIC_TIMEOUT | MANUAL_REVIEW | AML, CIC |
| FUN-008 | RULE_REJECT | REJECTED | AML, CIC, eKYC, Rule |

Mỗi scenario còn replay submit sau khi underwriting đã terminal. Replay phải
trả lại original PENDING_EVALUATION acceptance và không gọi provider lần nữa.

## 3. Điều kiện trước khi chạy

Chạy từ workspace root trên macOS:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
./scripts/start-apps.sh
```

Ba application phải được start bằng `scripts/start-apps.sh` để script có log
chuẩn dùng cho sensitive-data scan.

Script dùng `simulator_db` như local test seam để set profile, reset journal và
đọc journal trong khi Simulator chính vẫn phục vụ REST/gRPC. Không chạy song
song một acceptance script khác có dùng chung fault profile.

Kiểm tra:

```bash
curl -fsS http://127.0.0.1:8080/actuator/health | jq .
curl -fsS http://127.0.0.1:8081/actuator/health | jq .
curl -fsS http://127.0.0.1:8082/actuator/health | jq .
```

Saga local worker phải bật. Giá trị mặc định là:

```text
SAGA_UNDERWRITING_WORKER_ENABLED=true
SAGA_UNDERWRITING_MAX_ATTEMPTS=3
```

Không in hoặc lưu Customer Token. Script tự lấy token và chỉ giữ trong memory.

## 4. Chạy thử không lưu evidence

```bash
./scripts/test-vs-05-underwriting.sh
```

Script tạo bốn loan application local và reset Simulator journal/profile giữa
các scenario. Nó không xóa Saga database.

Kết quả cuối cần có:

```text
SCENARIO_OK name=scenario-approve ...
SCENARIO_OK name=scenario-fun-006-aml-hard-hit ...
SCENARIO_OK name=scenario-fun-007-cic-timeout ...
SCENARIO_OK name=scenario-fun-008-rule-reject ...
VS_05_UNDERWRITING_OK scenarios=4
```

## 5. Chạy và lưu evidence

```bash
mkdir -p evidence/VS-05-underwriting
set -o pipefail

VS05_EVIDENCE_DIR="evidence/VS-05-underwriting" \
  ./scripts/test-vs-05-underwriting.sh \
  2>&1 \
  | tee evidence/VS-05-underwriting/service-integration-run.txt
```

Nếu script fail, không chỉnh response, journal hoặc database evidence bằng tay.
Đọc application ID/correlation ID trong lỗi rồi kiểm tra đúng boundary.

## 6. Evidence được tạo

Mỗi scenario có:

```text
summary.txt
original-response.json
replay-response.json
journal.txt
```

Top-level có:

```text
runtime-versions.txt
service-integration-summary.txt
absence-checks.txt
sensitive-data-scan.txt
service-integration-run.txt
```

Request body, JWT, client secret, customer subject, CIF và full database dump
không được lưu vào evidence.

## 7. Cách điều tra lỗi

### Original submit không trả 202

Kiểm tra BFF health, Saga health, Customer Token và BFF-to-Saga Service Token.
Tra log bằng correlation ID; không in token.

### Hồ sơ không terminal trong 40 giây

Kiểm tra Saga worker đang bật, worker log, `underwriting_execution` status,
Keycloak service-client configuration và Simulator health.

### Script báo còn unfinished execution trước lượt chạy

Không tiếp tục đổi global fault profile khi một execution khác còn READY hoặc
PROCESSING. Trước hết chờ local worker xử lý xong và chạy lại script.

Nếu đó chỉ là dữ liệu thử nghiệm cũ trong local disposable database, có thể
reset thủ công sau khi dừng application:

```bash
./scripts/stop-apps.sh

set -a
source .env.local
set +a

docker compose --env-file .env.local exec -T \
  -e PGPASSWORD="${SAGA_DB_PASSWORD}" \
  postgresql \
  psql \
    --username="${SAGA_DB_USER}" \
    --dbname="${SAGA_DB_NAME}" \
    --set=ON_ERROR_STOP=1 \
    --command="TRUNCATE TABLE underwriting_execution, loan_document_reference, loan_application, idempotency_record RESTART IDENTITY CASCADE;"

./scripts/start-apps.sh
```

Chỉ dùng lệnh này cho local test data có thể bỏ. Không dùng trên shared,
staging hoặc production database.

### CIC timeout tạo OPERATIONAL_FAILED

Kiểm tra CIC HTTP timeout có được Soft ACL map thành `UNCERTAIN` hay không.
Timeout phải dẫn tới MANUAL_REVIEW, không phải operational failure.

### Call count hoặc order sai

Đọc `journal.txt`. AML hard hit phải dừng ngay sau AML; CIC timeout phải dừng
sau CIC. Không nới expected count để làm script pass.

### Operation ID sai

So sánh journal với `UW-<executionId>-<STEP>`. Không tạo UUID mới cho mỗi retry
của cùng logical step.

### Replay trả terminal state

Kiểm tra idempotency response snapshot. Replay của submit phải trả original
PENDING_EVALUATION acceptance, không phải current application state.

## 8. Dừng local environment

```bash
./scripts/stop-apps.sh
./scripts/stop-local.sh
```
