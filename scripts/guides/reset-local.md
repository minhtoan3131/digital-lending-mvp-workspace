# `reset-local.sh`

## 1. Mục đích

`reset-local.sh` dùng để reset sạch hạ tầng local của MVP.

Script sẽ xóa:

```text id="89hcxg"
Container local
Docker Compose volumes
Dữ liệu PostgreSQL
Dữ liệu Keycloak
Dữ liệu DMS volume
Container còn sót của service đã bỏ khỏi compose.yaml
```

Đây là thao tác phá hủy dữ liệu local. Chỉ dùng khi muốn đưa môi trường về trạng thái sạch.

---

## 2. Vị trí file

```text id="a4szl0"
scripts/reset-local.sh
```

Chạy từ workspace root:

```bash id="gjm3hv"
./scripts/reset-local.sh --force
```

---

## 3. Cú pháp

```bash id="wibkhw"
./scripts/reset-local.sh --force
```

Script bắt buộc có tham số:

```text id="31gibs"
--force
```

Nếu không truyền `--force`, script sẽ không chạy reset và chỉ in cảnh báo sử dụng.

---

## 4. Script làm gì?

Khi chạy đúng cú pháp, script thực hiện:

```bash id="06u5ds"
docker compose --env-file .env.local down -v --remove-orphans
docker volume rm --force digital_lending_dms_binary_volume
```

Ý nghĩa:

```text id="e2jc83"
down
→ Dừng và xóa container/network của Compose project.

-v
→ Xóa volume mà các service trong compose.yaml đang dùng.

--remove-orphans
→ Xóa cả container của service không còn trong compose.yaml, để network được gỡ.

docker volume rm
→ DMS volume không gắn vào service nào nên `down -v` không xóa; phải xóa riêng.
```

Ba application đang chạy không bị script này dừng. Chạy `./scripts/stop-apps.sh` trước.

Volume cũ của service đã bỏ (ví dụ `digital_lending_redis_data`) không còn được script xóa; xóa tay bằng
`docker volume rm <tên volume>`.

Sau khi hoàn tất, script in:

```text id="zksbvr"
LOCAL_INFRASTRUCTURE_RESET_OK
```

---

## 5. Điều kiện cần có

Trước khi chạy, cần có file:

```text id="c74u4v"
.env.local
```

Nếu thiếu `.env.local`, script sẽ báo lỗi và dừng.

---

## 6. Khi nào nên dùng?

Nên dùng `reset-local.sh` khi:

```text id="kb9d72"
Muốn xóa sạch dữ liệu local để test lại từ đầu.
PostgreSQL/Keycloak local bị lệch trạng thái.
Đã sửa init script hoặc realm import và muốn chạy lại từ đầu.
Muốn thu evidence trên môi trường sạch.
```

Không dùng nếu chỉ muốn tắt môi trường tạm thời. Khi đó dùng:

```bash id="m3whlh"
./scripts/stop-local.sh
```

---

## 7. Quy trình thường dùng

Reset sạch:

```bash id="84ib1k"
./scripts/reset-local.sh --force
```

Start lại hạ tầng:

```bash id="9h4khg"
./scripts/start-local.sh
```

Kiểm tra lại:

```bash id="sa78v7"
./scripts/health-check.sh
```
