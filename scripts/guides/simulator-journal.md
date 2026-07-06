# `simulator-journal.sh`

## 1. Mục đích

`simulator-journal.sh` dùng để đọc hoặc reset Simulator call journal trong môi trường local.

Call journal là nhật ký kỹ thuật ghi nhận các logical provider call mà BFF hoặc Saga gọi tới `external-systems-simulator`.

Script này chỉ phục vụ local development và test. Nó không phải business API, không dùng cho Production và không được gọi bởi BFF hoặc Saga.

---

## 2. Vị trí file

```text
scripts/simulator-journal.sh
```

Chạy từ workspace root:

```bash
./scripts/simulator-journal.sh list
```

---

## 3. Cú pháp

```bash
./scripts/simulator-journal.sh list
./scripts/simulator-journal.sh list --correlation-id <UUID>
./scripts/simulator-journal.sh list --operation-id <OPERATION_ID>
./scripts/simulator-journal.sh reset
```

Ý nghĩa:

```text
list
→ Hiển thị toàn bộ call journal hiện tại.

list --correlation-id <UUID>
→ Hiển thị các record theo correlation ID.

list --operation-id <OPERATION_ID>
→ Hiển thị các record theo provider operation ID.

reset
→ Xóa toàn bộ call journal.
```

---

## 4. Output thành công

### 4.1. List

Lệnh:

```bash
./scripts/simulator-journal.sh list
```

Output quan trọng có dạng:

```text
journalCommand=list
recordCount=1
entry id=... callName=CRM_GET correlationId=... operationId=... resultStatus=SUCCESS recordedAt=... detail=...
SIMULATOR_JOURNAL_LIST_OK
```

Ý nghĩa:

```text
recordCount
→ Số journal record được tìm thấy.

callName
→ Tên logical provider call, ví dụ CRM_GET hoặc CORE_POST.

correlationId
→ Correlation ID được truyền qua request hoặc test setup.

operationId
→ Provider operation ID nếu có.

resultStatus
→ Trạng thái kỹ thuật của provider call.

detail
→ Mô tả kỹ thuật ngắn đã được sanitize.
```

---

### 4.2. Reset

Lệnh:

```bash
./scripts/simulator-journal.sh reset
```

Output quan trọng có dạng:

```text
journalCommand=reset
deletedRecords=3
SIMULATOR_JOURNAL_RESET_OK
```

Ý nghĩa:

```text
deletedRecords
→ Số journal record đã bị xóa.
```

---

## 5. Output thất bại

Nếu command lỗi, script trả exit code khác `0`.

Output có thể có dạng:

```text
SIMULATOR_JOURNAL_FAILED command=list
```

Ví dụ lỗi thường gặp:

```text
ERROR: .env.local not found.
ERROR: unsupported journal list arguments.
ERROR: reset does not accept arguments.
correlation-id must be a valid UUID.
```

---

## 6. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. PostgreSQL local đang chạy.
4. simulator_db đã tồn tại.
5. Migration của external-systems-simulator chạy được.
```

Thông thường nên chạy:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
```

Sau đó mới chạy:

```bash
./scripts/simulator-journal.sh list
```

---

## 7. Lưu ý phạm vi

Script này chỉ đọc hoặc reset call journal.

Ở foundation stage, call journal có thể chỉ có record do test hoặc technical writer tạo ra. Provider endpoint thật có thể chưa ghi journal nếu provider đó chưa được triển khai.

Script này chưa có nghĩa là các provider sau đã hoàn thành:

```text
CRM
Core Balance
DMS
AML
CIC
eKYC
Rule Engine
Fee Service
Core Banking
```

---

## 8. Dữ liệu không được lưu trong journal

Call journal không được lưu:

```text
JWT.
Authorization header.
Access token.
Refresh token.
Client secret.
Database password.
Raw request body.
Raw response body.
Raw PII.
Document binary.
```

Journal chỉ nên lưu thông tin kỹ thuật tối thiểu để chứng minh call count và hỗ trợ debug.

