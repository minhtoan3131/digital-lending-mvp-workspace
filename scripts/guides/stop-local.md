# `stop-local.sh`

## 1. Mục đích

`stop-local.sh` dùng để dừng môi trường local của MVP nhưng giữ lại dữ liệu trong volume.

Script phù hợp khi muốn tắt container sau khi làm việc xong, nhưng vẫn muốn giữ nguyên dữ liệu local để lần sau chạy tiếp.

---

## 2. Vị trí file

```text id="12t3ew"
scripts/stop-local.sh
```

Chạy từ workspace root:

```bash id="9u04xg"
./scripts/stop-local.sh
```

---

## 3. Script làm gì?

Khi chạy, script thực hiện:

```bash id="75rkka"
docker compose --env-file .env.local down
```

Ý nghĩa:

```text id="d3h864"
down
→ Dừng và xóa container/network của Compose project.

Không có -v
→ Không xóa Docker volume.
```

Vì không dùng `-v`, dữ liệu local vẫn được giữ lại, ví dụ:

```text id="macjc7"
PostgreSQL data
Redis data nếu đang dùng volume
Keycloak data
DMS binary volume
```

---

## 4. Cú pháp sử dụng

```bash id="1dr6oc"
./scripts/stop-local.sh
```

Script hiện không nhận tham số.

---

## 5. Output thành công

Khi chạy thành công, script in:

```text id="xaqiiz"
Stopping local containers and keeping volumes...
LOCAL_INFRASTRUCTURE_STOPPED
```

Dòng quan trọng nhất là:

```text id="8eeur1"
LOCAL_INFRASTRUCTURE_STOPPED
```

---

## 6. Điều kiện cần có

Cần có file:

```text id="f54x9e"
.env.local
```

Nếu thiếu `.env.local`, script sẽ báo lỗi và dừng:

```text id="kdvm0o"
ERROR: .env.local not found.
```

---

## 7. Khi nào nên dùng?

Dùng `stop-local.sh` khi:

```text id="9iqg71"
Kết thúc phiên làm việc local.
Muốn tắt container để tiết kiệm tài nguyên.
Muốn dừng môi trường nhưng giữ dữ liệu để lần sau chạy tiếp.
```

Không dùng script này nếu muốn xóa sạch dữ liệu local. Khi muốn reset sạch, dùng:

```bash id="0qyw51"
./scripts/reset-local.sh --force
```

---

## 8. Quy trình thường dùng

Dừng môi trường:

```bash id="mmhwik"
./scripts/stop-local.sh
```

Lần sau start lại:

```bash id="y4oo7s"
./scripts/start-local.sh
```

Kiểm tra readiness:

```bash id="34b54h"
./scripts/health-check.sh
```


