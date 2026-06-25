# `start-apps.sh`

## 1. Mục đích

`start-apps.sh` dùng để khởi động ba Spring Boot application của MVP trên máy local:

```text
external-systems-simulator
lending-saga-orchestrator
lending-bff-gateway
```

Script này không khởi động PostgreSQL, Redis hoặc Keycloak. Hạ tầng local phải được start trước bằng:

```bash
./scripts/start-local.sh
```

Sau đó kiểm tra hạ tầng:

```bash
./scripts/health-check.sh
```

---

## 2. Vị trí file

```text
scripts/start-apps.sh
```

Chạy từ workspace root:

```bash
./scripts/start-apps.sh
```

---

## 3. Script start app theo thứ tự nào?

Script start theo thứ tự downstream trước, upstream sau:

```text
1. external-systems-simulator  → port 8082
2. lending-saga-orchestrator   → port 8081
3. lending-bff-gateway         → port 8080
```

Lý do: về runtime, BFF sẽ gọi Saga, Saga/BFF sẽ gọi Simulator. Vì vậy khi chạy local, nên start Simulator trước, sau đó Saga, cuối cùng là BFF.

---

## 4. Script làm gì?

Khi chạy, script thực hiện:

```text
1. Kiểm tra .env.local có tồn tại không.
2. Load biến môi trường từ .env.local.
3. Tạo thư mục lưu PID và log.
4. Kiểm tra từng application có thư mục, pom.xml và mvnw hợp lệ không.
5. Kiểm tra port local có đang bị chiếm không.
6. Start từng application bằng ./mvnw spring-boot:run.
7. Ghi log riêng cho từng application.
8. Ghi PID riêng cho từng application.
9. Chờ từng application trả /actuator/health = UP.
```

---

## 5. Port mặc định

```text
lending-bff-gateway         → 8080
lending-saga-orchestrator   → 8081
external-systems-simulator  → 8082
```

Script truyền port qua biến môi trường:

```text
SERVER_PORT
```

nên không phụ thuộc hoàn toàn vào `application.yml` của từng app.

---

## 6. Profile mặc định

Script chạy các app với Spring profile:

```text
local
```

Có thể đổi profile bằng biến:

```bash
SPRING_PROFILE=dev ./scripts/start-apps.sh
```

Nếu không truyền gì, mặc định là:

```text
local
```

---

## 7. Log và PID nằm ở đâu?

Script ghi log vào:

```text
.local/app-logs/
```

Ví dụ:

```text
.local/app-logs/external-systems-simulator.log
.local/app-logs/lending-saga-orchestrator.log
.local/app-logs/lending-bff-gateway.log
```

Script ghi PID vào:

```text
.local/app-pids/
```

Ví dụ:

```text
.local/app-pids/external-systems-simulator.pid
.local/app-pids/lending-saga-orchestrator.pid
.local/app-pids/lending-bff-gateway.pid
```

Nên thêm thư mục sau vào `.gitignore`:

```gitignore
.local/
```

---

## 8. Output thành công

Khi chạy thành công, cuối terminal sẽ có:

```text
START_APPS_OK
```

Kèm các health URL:

```text
external-systems-simulator  http://127.0.0.1:8082/actuator/health
lending-saga-orchestrator   http://127.0.0.1:8081/actuator/health
lending-bff-gateway         http://127.0.0.1:8080/actuator/health
```

---

## 9. Điều kiện cần có trước khi chạy

Trước khi chạy, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. .env.local đã tồn tại.
3. PostgreSQL, Redis và Keycloak đã được start.
4. ./scripts/health-check.sh đã pass.
5. Ba application có Maven Wrapper hợp lệ.
6. Port 8080, 8081, 8082 chưa bị process khác chiếm.
```

Quy trình thường dùng:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
./scripts/start-apps.sh
```

---

## 10. Cách xem log

Xem log BFF:

```bash
tail -f .local/app-logs/lending-bff-gateway.log
```

Xem log Saga:

```bash
tail -f .local/app-logs/lending-saga-orchestrator.log
```

Xem log Simulator:

```bash
tail -f .local/app-logs/external-systems-simulator.log
```

---

## 11. Cách dừng app

Hiện tại chưa có `stop-apps.sh`.

Có thể dừng thủ công bằng PID file:

```bash
kill "$(cat .local/app-pids/lending-bff-gateway.pid)"
kill "$(cat .local/app-pids/lending-saga-orchestrator.pid)"
kill "$(cat .local/app-pids/external-systems-simulator.pid)"
```

Sau khi dừng, có thể xóa PID cũ:

```bash
rm -f .local/app-pids/*.pid
```

Nên tạo thêm `scripts/stop-apps.sh` sau này để dừng ba app gọn hơn.

---

## 12. Lỗi thường gặp

### 12.1. Thiếu `.env.local`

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

### 12.2. Port đã bị chiếm

Lỗi:

```text
ERROR: Port 8080 is already in use.
```

Cách kiểm tra trên macOS:

```bash
lsof -iTCP:8080 -sTCP:LISTEN -Pn
```

Dừng process đang chiếm port hoặc đổi port trong script.

---

### 12.3. Application không lên `UP`

Nếu app không trả health `UP`, script sẽ báo lỗi và chỉ ra file log.

Ví dụ:

```text
ERROR: lending-bff-gateway did not become ready in time.
Log file: .local/app-logs/lending-bff-gateway.log
```

Cách xử lý:

```bash
tail -n 200 .local/app-logs/lending-bff-gateway.log
```

---

## 13. Tóm tắt nhanh

Start hạ tầng:

```bash
./scripts/start-local.sh
```

Kiểm tra hạ tầng:

```bash
./scripts/health-check.sh
```

Start ba application:

```bash
./scripts/start-apps.sh
```

Kết quả mong đợi:

```text
START_APPS_OK
```
