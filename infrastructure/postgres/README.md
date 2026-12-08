# PostgreSQL local

[`001-create-local-databases.sh`](001-create-local-databases.sh) chạy một lần khi PostgreSQL khởi động trên volume trống. Script tạo ba database, mỗi database có user riêng:

| Database | User | Dùng cho |
|---|---|---|
| `saga_db` | `saga_user` | Saga |
| `simulator_db` | `simulator_user` | Simulator |
| `keycloak_db` | `keycloak_user` | Keycloak |

Mỗi user là chủ của đúng một database. Trên từng database, script còn chạy `REVOKE CONNECT ... FROM PUBLIC` và `REVOKE ALL ON SCHEMA public FROM PUBLIC`, nên user của ứng dụng này không kết nối được vào database của ứng dụng khác. Ranh giới dữ liệu giữa các ứng dụng vì vậy do PostgreSQL chặn, không chỉ dựa vào quy ước.

Tên và mật khẩu đọc từ `.env.local` qua `compose.yaml`. Script không chạy lại khi volume đã có dữ liệu. Muốn tạo lại từ đầu, dùng `scripts/local/reset-infra.sh --force` (xóa hết dữ liệu local).

Bảng nghiệp vụ không nằm ở đây. Saga và Simulator tự tạo bảng bằng Flyway trong `src/main/resources/db/migration` của từng ứng dụng.
