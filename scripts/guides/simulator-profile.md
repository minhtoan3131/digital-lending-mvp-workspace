# `simulator-profile.sh`

## 1. Mục đích

`simulator-profile.sh` dùng để `show`, `set` hoặc `reset` fault profile của `external-systems-simulator` trong môi trường local.

`fault profile` là cấu hình kỹ thuật cho biết Simulator đang bật chế độ mô phỏng lỗi nào.

Script này chỉ phục vụ local development và test. Nó không phải business API, không dùng cho Production và không được gọi bởi BFF hoặc Saga.

---

## 2. Vị trí file

```text
scripts/simulator-profile.sh
```

Chạy từ workspace root:

```bash
./scripts/simulator-profile.sh show
```

Không nên chạy từ bên trong thư mục `scripts/`, vì script mặc định đọc file `.env.local` tại workspace root.

---

## 3. Cú pháp

```bash
./scripts/simulator-profile.sh show
./scripts/simulator-profile.sh set <PROFILE>
./scripts/simulator-profile.sh reset
```

Trong đó:

```text
show
→ Hiển thị fault profile hiện tại.

set <PROFILE>
→ Đặt active fault profile.

reset
→ Đưa active fault profile về NONE.
```

---

## 4. Các profile thường dùng

Các profile phụ thuộc vào enum hiện tại trong Simulator.

Ví dụ:

```text
NONE
CRM_UNAVAILABLE
CORE_BALANCE_UNAVAILABLE
DMS_UNAVAILABLE
UNDERWRITING_PROVIDER_UNAVAILABLE
FEE_UNAVAILABLE
CORE_UNKNOWN_OUTCOME
```

Ý nghĩa của profile ở giai đoạn foundation chỉ là trạng thái cấu hình được lưu trong `simulator_db`.

Việc provider endpoint thật sự trả lỗi theo profile phụ thuộc vào provider implementation tương ứng sau này.

---

## 5. Output thành công

Script có output riêng cho từng command để dễ nhìn kết quả.

### 5.1. `show`

Lệnh:

```bash
./scripts/simulator-profile.sh show
```

Output quan trọng có dạng:

```text
profileCommand=show
activeProfile=CRM_UNAVAILABLE
description=CRM is unavailable.
updatedAt=2026-07-04T15:01:52.098290Z
SIMULATOR_PROFILE_SHOW_OK
```

Ý nghĩa:

```text
activeProfile
→ Fault profile hiện tại.

description
→ Mô tả ngắn của profile.

updatedAt
→ Thời điểm profile được cập nhật lần gần nhất.

SIMULATOR_PROFILE_SHOW_OK
→ Command show đã chạy thành công.
```

---

### 5.2. `set`

Lệnh:

```bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
```

Output quan trọng có dạng:

```text
profileCommand=set
activeProfile=CRM_UNAVAILABLE
changed=true
SIMULATOR_PROFILE_SET_OK profile=CRM_UNAVAILABLE
```

Ý nghĩa:

```text
activeProfile
→ Profile sau khi set.

changed=true
→ Profile mới khác profile trước đó.

changed=false
→ Profile được set trùng với profile đang active.

SIMULATOR_PROFILE_SET_OK
→ Command set đã chạy thành công.
```

---

### 5.3. `reset`

Lệnh:

```bash
./scripts/simulator-profile.sh reset
```

Output quan trọng có dạng:

```text
profileCommand=reset
activeProfile=NONE
changed=true
SIMULATOR_PROFILE_RESET_OK
```

Ý nghĩa:

```text
activeProfile=NONE
→ Simulator đã được đưa về trạng thái không bật fault profile.

changed=true
→ Trước đó active profile không phải NONE.

changed=false
→ Trước đó active profile đã là NONE.

SIMULATOR_PROFILE_RESET_OK
→ Command reset đã chạy thành công.
```

---

## 6. Output thất bại

Nếu command lỗi, script sẽ trả exit code khác `0`.

Output lỗi có thể có dạng:

```text
SIMULATOR_PROFILE_FAILED command=set
```

Ví dụ lỗi thường gặp:

```text
ERROR: .env.local not found.
ERROR: profile name is required.
ERROR: unsupported simulator profile command.
Unsupported fault profile.
```

Cách kiểm tra exit code:

```bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
echo $?
```

Expected khi thành công:

```text
0
```

---

## 7. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. PostgreSQL local đang chạy.
4. simulator_db đã tồn tại.
5. User database của Simulator kết nối được vào simulator_db.
6. Migration của external-systems-simulator chạy được.
```

Thông thường nên chạy:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
```

Sau đó mới chạy:

```bash
./scripts/simulator-profile.sh show
```

---

## 8. Ví dụ thường dùng

### 8.1. Xem profile hiện tại

```bash
./scripts/simulator-profile.sh show
```

---

### 8.2. Bật profile CRM unavailable

```bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
```

Kiểm tra lại:

```bash
./scripts/simulator-profile.sh show
```

---

### 8.3. Reset profile về NONE

```bash
./scripts/simulator-profile.sh reset
```

Kiểm tra lại:

```bash
./scripts/simulator-profile.sh show
```

---

## 9. Kiểm tra trực tiếp trong database

Có thể kiểm tra trạng thái profile trong `simulator_db`.

```bash
set -a
source .env.local
set +a

PGPASSWORD="${SIMULATOR_DB_PASSWORD}" psql \
  -h 127.0.0.1 \
  -p 5432 \
  -U "${SIMULATOR_DATABASE_USERNAME}" \
  -d simulator_db \
  -c "select profile_key, active_profile, description, updated_at from simulator_fault_profile;"
```

Expected sau khi reset:

```text
ACTIVE | NONE | No simulator fault profile is active.
```

---

## 10. Lưu ý phạm vi

Script này chỉ quản lý trạng thái fault profile.

Ở foundation stage, script chứng minh:

```text
set hoạt động.
show hoạt động.
reset hoạt động.
profile được lưu trong simulator_db.
profile không mất sau khi app khởi động lại.
```

Script này chưa có nghĩa là provider endpoint đã thật sự trả lỗi theo profile.

Không dùng script này để:

```text
Gọi business API.
Tạo LoanApplication.
Tạo DisbursementTransaction.
Tạo OutboxEvent.
Tạo DlqRecord.
Đọc hoặc ghi saga_db.
Đọc hoặc ghi keycloak_db.
Điều khiển lỗi bằng request header từ BFF hoặc Saga.
```

---

## 11. Lỗi thường gặp

### 11.1. Thiếu `.env.local`

Nếu workspace root không có `.env.local`, script sẽ báo:

```text
ERROR: .env.local not found.
```

Cách xử lý:

```bash
cp .env.local.example .env.local
chmod 600 .env.local
```

Sau đó kiểm tra lại các giá trị trong `.env.local`.

---

### 11.2. Thiếu profile khi dùng `set`

Nếu chạy:

```bash
./scripts/simulator-profile.sh set
```

script sẽ báo:

```text
ERROR: profile name is required.
```

Cách xử lý:

```bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
```

---

### 11.3. Sai tên profile

Nếu profile không được Simulator hỗ trợ, command sẽ thất bại.

Ví dụ:

```bash
./scripts/simulator-profile.sh set UNKNOWN_PROFILE
```

Lỗi có thể có dạng:

```text
Unsupported fault profile
SIMULATOR_PROFILE_FAILED command=set
```

Cách xử lý:

```bash
./scripts/simulator-profile.sh set CRM_UNAVAILABLE
```

hoặc reset:

```bash
./scripts/simulator-profile.sh reset
```

---

### 11.4. PostgreSQL chưa chạy

Nếu PostgreSQL local chưa chạy, Simulator sẽ không kết nối được database.

Cách xử lý:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
```

