# `stop-apps.sh`

## 1. Mục đích

`stop-apps.sh` dùng để dừng ba Spring Boot application local đã được start bằng `start-apps.sh`.

Script dừng các application sau:

```text id="d45bz9"
lending-bff-gateway
lending-saga-orchestrator
external-systems-simulator
```

Script này chỉ dừng application process. Script không dừng PostgreSQL, Redis hoặc Keycloak.

---

## 2. Vị trí file

```text id="4pdepm"
scripts/stop-apps.sh
```

Chạy từ workspace root:

```bash id="knzbq3"
./scripts/stop-apps.sh
```

---

## 3. Script dừng app theo thứ tự nào?

Script dừng theo thứ tự upstream trước, downstream sau:

```text id="9p4sfq"
1. lending-bff-gateway
2. lending-saga-orchestrator
3. external-systems-simulator
```

Lý do: BFF phụ thuộc Saga, Saga/BFF phụ thuộc Simulator. Khi tắt local, nên dừng BFF trước, sau đó Saga, cuối cùng Simulator.

---

## 4. Script làm gì?

Khi chạy, script thực hiện:

```text id="g4sj7i"
1. Tìm PID file trong .local/app-pids/.
2. Đọc PID của từng application.
3. Kiểm tra process còn đang chạy không.
4. Gửi tín hiệu dừng process.
5. Chờ process dừng.
6. Xóa PID file sau khi process đã dừng.
```

PID file nằm tại:

```text id="wzlp6e"
.local/app-pids/
```

Ví dụ:

```text id="talt5r"
.local/app-pids/lending-bff-gateway.pid
.local/app-pids/lending-saga-orchestrator.pid
.local/app-pids/external-systems-simulator.pid
```

---

## 5. Cú pháp sử dụng

Dừng bình thường:

```bash id="om58fo"
./scripts/stop-apps.sh
```

Dừng cưỡng bức nếu process không chịu dừng:

```bash id="stvv5l"
./scripts/stop-apps.sh --force
```

Xem hướng dẫn nhanh:

```bash id="6fh2f1"
./scripts/stop-apps.sh --help
```

---

## 6. Output thành công

Khi chạy thành công, terminal sẽ có dạng:

```text id="7kf149"
STOP_APPS_START
ROOT_DIR=/path/to/digital-lending-mvp-workspace
PID_DIR=/path/to/digital-lending-mvp-workspace/.local/app-pids
APP_STOPPING app=lending-bff-gateway pid=12345
APP_STOPPED app=lending-bff-gateway pid=12345
APP_STOPPING app=lending-saga-orchestrator pid=12346
APP_STOPPED app=lending-saga-orchestrator pid=12346
APP_STOPPING app=external-systems-simulator pid=12347
APP_STOPPED app=external-systems-simulator pid=12347
STOP_APPS_OK
```

Dòng quan trọng nhất là:

```text id="ow8u08"
STOP_APPS_OK
```

---

## 7. Khi nào dùng `--force`?

Thông thường chỉ cần:

```bash id="zh2fa6"
./scripts/stop-apps.sh
```

Chỉ dùng `--force` khi script báo app vẫn còn chạy:

```text id="su1gm1"
APP_STILL_RUNNING app=...
Use: ./scripts/stop-apps.sh --force
```

Khi đó chạy:

```bash id="vijxao"
./scripts/stop-apps.sh --force
```

`--force` dùng `SIGKILL`, tức là yêu cầu hệ điều hành dừng process ngay. Không nên dùng mặc định nếu app có thể dừng bình thường.

---

## 8. Lưu ý

`stop-apps.sh` không xóa log file.

Log vẫn nằm ở:

```text id="ikdxcx"
.local/app-logs/
```

Ví dụ:

```text id="mcw4fs"
.local/app-logs/lending-bff-gateway.log
```

Nếu muốn xóa log local:

```bash id="yabj5f"
rm -f .local/app-logs/*.log
```

Không commit thư mục `.local/` vào Git. Nên có trong `.gitignore`:

```gitignore id="bj756o"
.local/
```

---

## 9. Quy trình thường dùng

Start hạ tầng:

```bash id="qmjtmj"
./scripts/start-local.sh
```

Start ba application:

```bash id="iz01vx"
./scripts/start-apps.sh
```

Dừng ba application:

```bash id="gdnizz"
./scripts/stop-apps.sh
```

Dừng hạ tầng nhưng giữ volume:

```bash id="e8tmh9"
./scripts/stop-local.sh
```

---

## 10. Tóm tắt nhanh

Dừng ba application:

```bash id="lityj8"
./scripts/stop-apps.sh
```

Dừng cưỡng bức nếu cần:

```bash id="by1t1c"
./scripts/stop-apps.sh --force
```

Kết quả mong đợi:

```text id="e45u60"
STOP_APPS_OK
```
