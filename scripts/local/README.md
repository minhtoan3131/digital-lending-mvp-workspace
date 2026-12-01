# Hạ tầng và ứng dụng local

| Script | Làm gì |
|---|---|
| `start-infra.sh` | Tạo volume DMS nếu chưa có, khởi động PostgreSQL và Keycloak bằng Docker Compose. |
| `check-infra.sh` | Kiểm tra Compose, PostgreSQL và ba database, realm Keycloak, việc cấp token cho khách hàng/nhân viên/service, quyền ghi volume DMS. Không để lại file nào. |
| `start-apps.sh` | Chạy nền Simulator (8082), Saga (8081), BFF (8080) bằng Maven Wrapper và chờ từng app sẵn sàng. Log ở `.local/app-logs/`, PID ở `.local/app-pids/`. |
| `stop-apps.sh` | Dừng ba ứng dụng theo PID file. Thêm `--force` để buộc dừng. |
| `stop-infra.sh` | Dừng container, **giữ nguyên** dữ liệu. |
| `reset-infra.sh --force` | **Xóa hẳn** container và volume: toàn bộ dữ liệu PostgreSQL, Keycloak và DMS. Không khôi phục được. Thiếu `--force` thì script chỉ in hướng dẫn. |

Thứ tự thường dùng:

```bash
scripts/local/start-infra.sh
```

```bash
scripts/local/check-infra.sh
```

```bash
scripts/local/start-apps.sh
```

Tắt khi xong việc:

```bash
scripts/local/stop-apps.sh
```

```bash
scripts/local/stop-infra.sh
```
