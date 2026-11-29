# `health-check.sh`

## 1. Mục đích

`health-check.sh` dùng để kiểm tra hạ tầng local tối thiểu của MVP đã sẵn sàng hay chưa.

Script hiện kiểm tra các phần chính:

```text id="cxv7m4"
Docker Compose config
Container đang chạy
PostgreSQL readiness
Database local bắt buộc
Keycloak realm
Customer token issuance
Operator token issuance
Service token issuance
DMS binary volume
```

Script này chưa kiểm tra business API, chưa kiểm tra BFF/Saga/Simulator application endpoint, chưa kiểm tra luồng end-to-end.

---

## 2. Vị trí file

```text id="thp3og"
scripts/health-check.sh
```

Chạy từ workspace root:

```bash id="j6vn25"
./scripts/health-check.sh
```

---

## 3. Cú pháp sử dụng

Chạy kiểm tra bình thường:

```bash id="bdl9cf"
./scripts/health-check.sh
```

Chạy kiểm tra và ghi evidence:

```bash id="s4frb1"
./scripts/health-check.sh --evidence
```

Script hiện chỉ hỗ trợ tham số:

```text id="l1wcl6"
--evidence
```

---

## 4. Script kiểm tra những gì?

### 4.1. Docker Compose config

Script chạy:

```text id="olzkmu"
docker compose --env-file .env.local config
```

Nếu config hợp lệ, output:

```text id="zbtr5d"
COMPOSE_CONFIG_OK
```

---

### 4.2. Container đang chạy

Script in danh sách container hiện tại bằng:

```text id="mgej89"
docker compose --env-file .env.local ps
```

Nếu chạy với `--evidence`, kết quả được ghi vào:

```text id="aa0dbf"
evidence/phase-2/compose-ps.txt
```

---

### 4.3. PostgreSQL readiness

Script kiểm tra PostgreSQL bằng `pg_isready`.

Nếu PostgreSQL sẵn sàng, output:

```text id="q0v7l5"
POSTGRES_READY_OK
```

---

### 4.4. Database local bắt buộc

Script kiểm tra các database local:

```text id="e2keku"
saga_db
simulator_db
keycloak_db
```

Tên database có thể được override bằng biến trong `.env.local`:

```text id="wupl28"
SAGA_DB_NAME
SIMULATOR_DB_NAME
KEYCLOAK_DB_NAME
```

Nếu chạy với `--evidence`, kết quả được ghi vào:

```text id="xw1baz"
evidence/phase-2/postgres-db-access-check.txt
```

---

### 4.5. Keycloak realm

Script gọi well-known endpoint của realm Keycloak:

```text id="p7xqs9"
http://127.0.0.1:8446/realms/<realm>/.well-known/openid-configuration
```

Realm mặc định:

```text id="jua8a7"
digital-lending-mvp
```

Có thể override bằng biến:

```text id="nvflw7"
KEYCLOAK_REALM
```

Ngay sau `start-local.sh`, Keycloak có thể chưa nhận request (lần đầu còn phải import realm). Script tự thử
lại tối đa hai phút, nên chạy được ngay sau khi start. Trong lúc chờ, mỗi lần thử hỏng in một dòng
`curl: (52) Empty reply from server` hoặc lỗi tương tự; đó không phải kết quả cuối.

Nếu thành công, output:

```text id="z65z63"
KEYCLOAK_REALM_OK
```

Nếu chạy với `--evidence`, thông tin `issuer`, `token_endpoint`, `jwks_uri` được ghi vào:

```text id="f3t09q"
evidence/phase-2/keycloak-health.json
```

---

### 4.6. Token issuance

Script kiểm tra Keycloak phát hành được ba loại token:

```text id="rlt165"
Customer Token
Operator Token
Service Token
```

Script không lưu nguyên token. Script chỉ đo độ dài access token và ghi kết quả dạng:

```text id="s3886d"
CUSTOMER_TOKEN_OK length=<number>
OPERATOR_TOKEN_OK length=<number>
SERVICE_TOKEN_OK length=<number>
```

Nếu chạy với `--evidence`, kết quả được ghi vào:

```text id="tlc8gc"
evidence/phase-2/keycloak-token-customer.txt
evidence/phase-2/keycloak-token-operator.txt
evidence/phase-2/keycloak-token-service.txt
```

---

### 4.7. DMS binary volume

Script kiểm tra Docker volume:

```text id="ttrj0e"
digital_lending_dms_binary_volume
```

Nội dung kiểm tra:

```text id="g87t14"
1. Volume tồn tại.
2. Có thể ghi file test vào volume.
3. Có thể đọc lại nội dung vừa ghi.
```

Nếu thành công, output:

```text id="qc1bo7"
DMS_VOLUME_EXISTS_AND_RW_OK
```

Nếu chạy với `--evidence`, kết quả được ghi vào:

```text id="v8se4n"
evidence/phase-2/dms-volume-check.txt
```

---

## 5. Output thành công

Khi toàn bộ kiểm tra pass, cuối output sẽ có dòng:

```text id="az6ypn"
LOCAL_INFRASTRUCTURE_HEALTH_OK
```

Đây là dòng quan trọng nhất.

Nếu script dừng giữa chừng, nghĩa là có một kiểm tra chưa đạt. Cần xem log ngay phía trên để biết lỗi nằm ở PostgreSQL, Keycloak, token hay DMS volume.

---

## 6. Evidence mode

Khi chạy:

```bash id="vla76j"
./scripts/health-check.sh --evidence
```

script ghi evidence vào:

```text id="pi4gyj"
evidence/phase-2/
```

Các file evidence chính:

```text id="xg9rlu"
compose-config.txt
compose-ps.txt
postgres-ready.txt
postgres-db-access-check.txt
keycloak-health.txt
keycloak-health.json
keycloak-token-customer.txt
keycloak-token-operator.txt
keycloak-token-service.txt
dms-volume-check.txt
```

Nguyên tắc hiện tại: evidence chỉ ghi trạng thái kiểm tra và độ dài token, không ghi nguyên access token.

---

## 7. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text id="zst9c3"
1. File .env.local tồn tại ở workspace root.
2. Docker đang chạy.
3. Đã chạy ./scripts/start-local.sh.
4. PostgreSQL và Keycloak container đã được start.
5. Keycloak realm đã được import đúng.
6. Máy có jq vì script dùng jq khi kiểm tra Keycloak và token.
```

Kiểm tra nhanh:

```bash id="81bf91"
./scripts/start-local.sh
./scripts/health-check.sh
```


