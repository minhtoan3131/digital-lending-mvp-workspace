# `test-vs-02-balance-unavailable.sh`

## 1. Mục đích

Script chạy FUN-003 qua BFF và Simulator thật.

```text
Customer Token
→ Dashboard API
→ CRM success
→ Core Balance CORE_BALANCE_UNAVAILABLE / 503
→ BFF trả UNAVAILABLE/null/VND
→ journal ghi CRM_GET và CORE_BALANCE_GET
```

## 2. Điều kiện chạy

```text
.env.local tồn tại.
Local infrastructure đang UP.
BFF và Simulator đang chạy code mới nhất.
curl, jq, uuidgen, awk và grep tồn tại.
W0–W3 của VS-02 đã hoàn thành.
```

## 3. Chạy

```bash
./scripts/start-local.sh
./scripts/start-apps.sh
./scripts/test-vs-02-balance-unavailable.sh
```

Output thành công:

```text
VS_02_BALANCE_UNAVAILABLE_OK
```

## 4. Script thay đổi trạng thái nào?

```text
Reset Simulator journal.
Set CORE_BALANCE_UNAVAILABLE.
Gọi Dashboard API.
Reset profile về NONE bằng cleanup trap.
```

Journal cũ không được khôi phục. Nếu script bị SIGKILL hoặc máy tắt đột ngột,
reset thủ công:

```bash
./scripts/simulator-profile.sh reset
./scripts/simulator-profile.sh show
```

Kết quả cần có:

```text
activeProfile=NONE
```

## 5. Script chứng minh

```text
HTTP 200.
Greeting AVAILABLE.
Balance UNAVAILABLE.
availableBalance field tồn tại và bằng null.
currency=VND.
CRM_GET=1/SUCCESS.
CORE_BALANCE_GET=1/UNAVAILABLE.
Correlation ID khớp response và journal.
Không có raw provider error trong response.
Không có token trong journal.
```

## 6. Script không chứng minh

```text
Core timeout thật.
Blocked/closed account.
Unsupported currency.
Malformed JSON.
Saga, LoanApplication hoặc financial flow.
```

Các provider-result variant được bảo vệ ở Core Balance adapter tests.