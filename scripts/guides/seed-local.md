# `seed-local.sh`

## 1. Mục đích

`seed-local.sh` dùng để chạy seed dữ liệu kỹ thuật tối thiểu cho `external-systems-simulator` trong môi trường local.

Script này phục vụ việc chuẩn bị trạng thái nền tảng của Simulator trước khi các test hoặc demo local cần sử dụng dữ liệu giả lập.

Ở giai đoạn hiện tại, script chỉ nên được hiểu là công cụ seed local cho Simulator. Nó không phải business API, không phải endpoint public, và không dùng cho Production.

---

## 2. Vị trí file

```text
scripts/seed-local.sh
```

File hướng dẫn tương ứng:

```text
scripts/guides/seed-local.md
```

Chạy script từ workspace root:

```bash
./scripts/seed-local.sh
```

Không nên chạy trực tiếp từ bên trong thư mục `scripts/`, vì script mặc định đọc file `.env.local` tại workspace root.

---

## 3. Script này làm gì?

Khi chạy, script sẽ:

```text
1. Kiểm tra file .env.local tồn tại.
2. Nạp biến môi trường từ .env.local.
3. Chuyển vào thư mục external-systems-simulator.
4. Khởi động Simulator ở chế độ command local.
5. Gọi seed command nội bộ của Simulator.
6. Kết thúc sau khi seed hoàn tất.
```

Script không khởi động toàn bộ business flow.

Script không gọi BFF.

Script không gọi Saga.

Script không gọi provider endpoint.

Script không gọi API nghiệp vụ vay.

---

## 4. Script này không dùng để làm gì?

`seed-local.sh` không dùng để:

```text
Tạo LoanApplication.
Tạo DisbursementTransaction.
Tạo OutboxEvent.
Tạo DlqRecord.
Tạo SecurityAuditEvent.
Chạy happy path end-to-end.
Kích hoạt fault profile.
Đọc hoặc reset call journal.
Gọi Dashboard, Upload, Submit hoặc Confirm Disbursement.
Expose HTTP admin endpoint.
```

Nếu cần fault profile, dùng script tương ứng cho fault profile.

Nếu cần call journal, dùng script tương ứng cho journal.

Nếu cần chạy demo, dùng script demo tương ứng.

---

## 5. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. PostgreSQL local đang chạy.
4. simulator_db đã tồn tại.
5. User database của Simulator kết nối được vào simulator_db.
6. external-systems-simulator build được.
7. Flyway migration của Simulator không lỗi.
```

Thông thường nên chạy:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
```

Sau đó mới chạy:

```bash
./scripts/seed-local.sh
```

---

## 6. Cú pháp

```bash
./scripts/seed-local.sh
```

Script hiện không nhận tham số.

Nếu sau này cần nhiều loại seed khác nhau, nên thêm rõ command hoặc script riêng. Không nên nhồi nhiều hành vi mơ hồ vào cùng một script.

---

## 7. Output thành công

Khi chạy thành công, script sẽ in log khởi động ngắn của Simulator và kết thúc bằng thông báo thành công.

Ví dụ:

```text
SIMULATOR_SEED_OK
```

Ý nghĩa:

```text
Seed command đã chạy xong.
Simulator đã ghi nhận seed theo logic nội bộ.
Không có lỗi kết nối database hoặc migration.
```

Thông báo này không có nghĩa là toàn bộ business data đã được tạo.

Nó chỉ xác nhận seed local của Simulator đã chạy thành công.

---

## 8. Kiểm tra kết quả seed

Có thể kiểm tra trực tiếp trong `simulator_db` bằng `psql`.

Ví dụ:

```bash
set -a
source .env.local
set +a

PGPASSWORD="${SIMULATOR_DB_PASSWORD}" psql \
  -h 127.0.0.1 \
  -p 5432 \
  -U "${SIMULATOR_DATABASE_USERNAME}" \
  -d simulator_db \
  -c "select * from simulator_seed_record order by seed_name;"
```

Tên biến môi trường thực tế phải theo `.env.local.example` hiện hành của dự án.

Nếu project đã thống nhất chỉ dùng một biến password như:

```text
SIMULATOR_DB_PASSWORD
```

thì không tạo thêm biến password thứ hai cho cùng một mục đích.

---

## 9. Tính idempotent

Seed local phải an toàn khi chạy nhiều lần.

Có thể chạy:

```bash
./scripts/seed-local.sh
./scripts/seed-local.sh
```

Kỳ vọng:

```text
Không tạo dữ liệu trùng.
Không làm hỏng trạng thái local.
Không cần reset database chỉ vì chạy seed lại.
```

Nếu seed chạy lần đầu tạo record, lần chạy sau nên bỏ qua record đã tồn tại hoặc cập nhật theo quy tắc seed đã định nghĩa.
