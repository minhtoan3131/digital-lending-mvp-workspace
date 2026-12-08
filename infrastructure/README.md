# Infrastructure

Cấu hình và tài nguyên cho hạ tầng local: PostgreSQL và Keycloak chạy bằng `compose.yaml` ở thư mục gốc. Khởi động và dừng bằng các script trong [`scripts/local/`](../scripts/local/README.md).

Thư mục này không chứa source code của ba ứng dụng, không phải Maven project và không dùng để tạo thư viện dùng chung.

| Thư mục | Nội dung |
|---|---|
| [`keycloak/`](keycloak/README.md) | Realm `digital-lending-mvp` được import khi Keycloak khởi động. |
| [`postgres/`](postgres/README.md) | Script tạo database và user khi PostgreSQL khởi động lần đầu. |
| [`certs/`](certs/README.md) | Chỗ để certificate local. Hiện chưa được dùng. |
| [`samples/`](samples/README.md) | Chỗ để sample request hoặc config không nhạy cảm. Hiện chỉ có README. |

Không commit secret thật, token, private key hay dữ liệu cá nhân vào thư mục này.
