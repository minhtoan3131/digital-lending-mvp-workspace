# Scripts

Mọi script chạy được từ bất kỳ thư mục nào và đọc cấu hình từ `.env.local` ở thư mục gốc repo.
Chỉ có một sự phụ thuộc: các script ở `tools/` và `demo/` cần hạ tầng và ứng dụng đã được khởi
động bằng các script trong `local/`. Ở `build/`, `mvn-test.sh` không cần gì; `mvn-verify.sh` cần
Docker với Saga và Simulator (BFF thì không), và cần thêm Keycloak local đang chạy khi chạy integration test của Saga. Ngoài ra, không
script nào gọi script ở thư mục khác.

| Thư mục | Dùng để | Xem |
|---|---|---|
| [`local/`](local/) | Khởi động, kiểm tra, dừng, reset hạ tầng (PostgreSQL, Keycloak) và ba ứng dụng | [local/README.md](local/README.md) |
| [`build/`](build/) | Build và chạy test từng ứng dụng | [build/README.md](build/README.md) |
| [`tools/`](tools/) | Công cụ khi phát triển: lấy token, bật lỗi giả lập, xem journal của Simulator | [tools/README.md](tools/README.md) |
| [`demo/`](demo/) | Demo các tính năng qua API công khai của BFF, có kiểm tra kết quả | [demo/README.md](demo/README.md) |

## Bắt đầu nhanh

```bash
cp .env.local.example .env.local && chmod 600 .env.local
```

```bash
scripts/local/start-infra.sh
```

```bash
scripts/local/check-infra.sh
```

```bash
scripts/local/start-apps.sh
```

```bash
scripts/demo/00-full-journey.sh
```

Demo **giữ lại dữ liệu** nó tạo ra, để bạn tự chạy lại các lệnh kiểm tra mà demo in ra. Dọn bằng
tay khi không cần nữa:

```bash
scripts/demo/cleanup.sh --all
```

Chi tiết ở [demo/README.md](demo/README.md#dữ-liệu-của-demo-và-cách-dọn-làm-thủ-công).

Cần có: Docker, JDK, `curl`, `jq`, `uuidgen`. Các script được viết cho Bash 3.2 có sẵn trên macOS.

Nếu gặp lỗi `permission denied` khi chạy một script (thường do tải repo dạng ZIP hoặc copy làm mất
quyền chạy của file), cấp lại quyền cho mọi script:

```bash
chmod +x scripts/*/*.sh
```

Hoặc gọi qua Bash mà không cần quyền chạy: `bash scripts/demo/00-full-journey.sh`.
