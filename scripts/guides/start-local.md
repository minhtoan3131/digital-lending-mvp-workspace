# `start-local.sh`

## 1. Mục đích

`start-local.sh` dùng để khởi động hạ tầng local tối thiểu của MVP.

Script hiện start các service sau:

```text
postgresql
redis
keycloak
```

Script chưa start ba application:

```text
lending-bff-gateway
lending-saga-orchestrator
external-systems-simulator
```

Ở giai đoạn hiện tại, script chủ yếu phục vụ việc dựng infrastructure local để test PostgreSQL, Redis, Keycloak, token issuance và DMS volume.

---

## 2. Vị trí file

```text
scripts/start-local.sh
```

Chạy từ workspace root:

```bash
./scripts/start-local.sh
```

---

## 3. Script làm gì?

Khi chạy, script thực hiện các bước chính:

```text
1. Kiểm tra file .env.local có tồn tại không.
2. Kiểm tra Docker có đang chạy và truy cập được không.
3. Tạo DMS binary volume nếu chưa tồn tại.
4. Start PostgreSQL, Redis và Keycloak bằng Docker Compose.
5. In danh sách container hiện tại.
6. Gợi ý chạy health-check.sh để kiểm tra readiness.
```

DMS volume được tạo với tên:

```text
digital_lending_dms_binary_volume
```

---

## 4. Cú pháp sử dụng

```bash
./scripts/start-local.sh
```

Script hiện không nhận tham số.

---

## 5. Output thành công

Khi chạy thành công, terminal sẽ có dạng:

```text
Ensuring DMS binary volume exists: digital_lending_dms_binary_volume
Starting local infrastructure: postgresql redis keycloak
Current containers:
...

Run health check:
  ./scripts/health-check.sh
```

Sau khi script chạy xong, nên kiểm tra readiness bằng:

```bash
./scripts/health-check.sh
```

Nếu cần lưu evidence:

```bash
./scripts/health-check.sh --evidence
```

---

## 6. Điều kiện cần có trước khi chạy

Cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local đã tồn tại.
3. Docker Desktop đang chạy.
4. compose.yaml có cấu hình postgresql, redis và keycloak.
```

Nếu chưa có `.env.local`, tạo từ file mẫu:

```bash
cp .env.local.example .env.local
chmod 600 .env.local
```

---

## 7. Lỗi thường gặp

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

Sau đó kiểm tra lại nội dung `.env.local`.

---

### 7.2. Docker chưa chạy

Lỗi:

```text
ERROR: Docker is not running or not accessible.
```

Cách xử lý:

```text
1. Mở Docker Desktop.
2. Chờ Docker chạy ổn định.
3. Chạy lại ./scripts/start-local.sh.
```

Có thể kiểm tra nhanh:

```bash
docker info
```

---

### 7.3. Container start nhưng chưa ready

`start-local.sh` chỉ start container. Container vừa start xong chưa chắc đã sẵn sàng nhận request.

Sau khi start, luôn chạy:

```bash
./scripts/health-check.sh
```

Dòng kết quả mong đợi:

```text
LOCAL_INFRASTRUCTURE_HEALTH_OK
```

---

## 8. Khi nào nên dùng?

Dùng `start-local.sh` khi:

```text
Bắt đầu phiên làm việc local.
Sau khi chạy stop-local.sh.
Sau khi reset local và muốn dựng lại hạ tầng.
Trước khi test token, PostgreSQL, Redis hoặc Keycloak.
```

Không dùng script này để reset dữ liệu. Nếu muốn reset sạch dữ liệu local, dùng:

```bash
./scripts/reset-local.sh --force
```


