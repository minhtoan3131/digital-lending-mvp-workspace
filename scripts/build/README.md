# Build và test

Ba ứng dụng không có `pom.xml` cha. Mỗi script gọi Maven Wrapper riêng của từng ứng dụng.
Tên ứng dụng viết tắt: `bff`, `saga`, `simulator`.

| Script | Làm gì |
|---|---|
| `build-all.sh` | Build và verify lần lượt cả ba ứng dụng. |
| `mvn-test.sh <app> [tên test...]` | Chạy unit test (`*Test`) của một ứng dụng, output gọn. |
| `mvn-verify.sh <app> [tên test...]` | Chạy unit test rồi integration test (`*IT`). Saga và Simulator cần Docker vì dùng Testcontainers cho PostgreSQL; Saga cần thêm Keycloak local đang chạy. BFF không cần gì thêm. |

`lib-mvn.sh` là phần dùng chung của `mvn-test.sh` và `mvn-verify.sh`, không chạy trực tiếp.

Ví dụ:

```bash
scripts/build/mvn-test.sh saga
```

```bash
scripts/build/mvn-test.sh saga SignLoanContractServiceTest
```

```bash
scripts/build/mvn-verify.sh bff --clean
```

Xem đầy đủ cú pháp (chọn method, wildcard, `--clean`) bằng `--help`.
