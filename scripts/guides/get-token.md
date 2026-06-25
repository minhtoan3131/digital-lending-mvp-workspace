# `get-token.sh`

## 1. Mục đích

`get-token.sh` dùng để lấy access token từ Keycloak local cho môi trường MVP.

Script này phục vụ việc test nhanh các security flow trong local, ví dụ:

```text
Customer gọi BFF.
Operator gọi Operations API.
BFF gọi Saga bằng service token.
Saga gọi Simulator bằng service token.
```

Script không dùng cho Production. Secret, user test và client test trong script chỉ phục vụ môi trường local development.

---

## 2. Vị trí file

```text
scripts/get-token.sh
```

Chạy script từ workspace root:

```bash
./scripts/get-token.sh customer
```

Không nên chạy từ bên trong thư mục `scripts/`, vì script mặc định đọc file `.env.local` tại workspace root.

---

## 3. Cú pháp

```bash
./scripts/get-token.sh customer [--raw]
./scripts/get-token.sh operator [--raw]
./scripts/get-token.sh service [--raw]
./scripts/get-token.sh saga-service [--raw]
```

Trong đó:

```text
customer
→ Lấy token cho Customer test user.

operator
→ Lấy token cho Operator test user.

service
→ Lấy token cho BFF service client.

saga-service
→ Lấy token cho Saga service client.

--raw
→ Chỉ in ra chuỗi access_token, không in toàn bộ JSON response.
```

---

## 4. Các loại token được hỗ trợ

### 4.1. `customer`

Lấy Customer Access Token bằng password grant.

Thông tin mặc định:

```text
client_id = local-customer-cli
username  = customer-user-001
password  = local_customer_password
```

Các giá trị này có thể được override bằng biến trong `.env.local`:

```text
LOCAL_CUSTOMER_CLIENT_ID
CUSTOMER_TEST_USERNAME
CUSTOMER_TEST_PASSWORD
```

Token này dùng để gọi các API dành cho khách hàng ở `lending-bff-gateway`.

Ví dụ:

```bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
```

---

### 4.2. `operator`

Lấy Operator Access Token bằng password grant.

Thông tin mặc định:

```text
client_id = local-operations-cli
username  = operator-001
password  = local_operator_password
```

Các giá trị này có thể được override bằng biến trong `.env.local`:

```text
LOCAL_OPERATIONS_CLIENT_ID
OPERATOR_TEST_USERNAME
OPERATOR_TEST_PASSWORD
```

Token này dùng cho các API vận hành, ví dụ manual resolution hoặc kiểm tra các endpoint dành cho operator sau này.

Ví dụ:

```bash
OPERATOR_TOKEN="$(./scripts/get-token.sh operator --raw)"
```

---

### 4.3. `service`

Lấy BFF Service Token bằng client credentials grant.

Thông tin mặc định:

```text
client_id     = lending-bff-gateway
client_secret = local_bff_service_client_secret
```

Các giá trị này có thể được override bằng biến trong `.env.local`:

```text
BFF_SERVICE_CLIENT_ID
BFF_SERVICE_CLIENT_SECRET
```

Token này đại diện cho `lending-bff-gateway` khi BFF gọi Saga hoặc Simulator bằng machine-to-machine authentication.

Ví dụ:

```bash
BFF_SERVICE_TOKEN="$(./scripts/get-token.sh service --raw)"
```

---

### 4.4. `saga-service`

Lấy Saga Service Token bằng client credentials grant.

Thông tin mặc định:

```text
client_id     = lending-saga-orchestrator
client_secret = local_saga_service_client_secret
```

Các giá trị này có thể được override bằng biến trong `.env.local`:

```text
SAGA_SERVICE_CLIENT_ID
SAGA_SERVICE_CLIENT_SECRET
```

Token này đại diện cho `lending-saga-orchestrator` khi Saga gọi Simulator bằng machine-to-machine authentication.

Ví dụ:

```bash
SAGA_SERVICE_TOKEN="$(./scripts/get-token.sh saga-service --raw)"
```

---

## 5. Output của script

Script có hai kiểu output.

---

## 5.1. Output mặc định: JSON response đầy đủ

Khi chạy không có `--raw`, script in ra toàn bộ JSON token response từ Keycloak.

Ví dụ:

```bash
./scripts/get-token.sh customer
```

Output có dạng:

```json
{
  "access_token": "eyJhbGciOiJSUzI1NiIs...",
  "expires_in": 300,
  "refresh_expires_in": 1800,
  "refresh_token": "eyJhbGciOiJIUzI1NiIs...",
  "token_type": "Bearer",
  "not-before-policy": 0,
  "session_state": "...",
  "scope": "lending.dashboard.read lending.application.submit ..."
}
```

Kiểu output này phù hợp khi cần kiểm tra Keycloak trả về gì, ví dụ:

```text
access_token
expires_in
refresh_token
token_type
scope
session_state
```

Dùng kiểu này khi cần debug token response.

---

## 5.2. Output `--raw`: chỉ in access token

Khi chạy có `--raw`, script chỉ in ra riêng giá trị của field:

```text
access_token
```

Ví dụ:

```bash
./scripts/get-token.sh customer --raw
```

Output có dạng:

```text
eyJhbGciOiJSUzI1NiIs...
```

Kiểu output này phù hợp để gán vào biến môi trường hoặc dùng trực tiếp trong lệnh `curl`.

Ví dụ:

```bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
```

Sau đó gọi API:

```bash
curl -i http://127.0.0.1:8080/api/v1/_security/customer-context \
  -H "Authorization: Bearer ${CUSTOMER_TOKEN}"
```

---

## 6. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text
1. Đang đứng ở workspace root.
2. File .env.local tồn tại.
3. Keycloak local đang chạy.
4. Realm local đã được import/seed đúng.
5. Client và user test đã tồn tại trong Keycloak.
6. Nếu dùng --raw thì máy cần có jq.
```

---

## 7. Các biến môi trường script sử dụng

Script đọc cấu hình từ file:

```text
.env.local
```

Các biến chính:

```text
KEYCLOAK_REALM
KEYCLOAK_TOKEN_ENDPOINT

LOCAL_CUSTOMER_CLIENT_ID
CUSTOMER_TEST_USERNAME
CUSTOMER_TEST_PASSWORD

LOCAL_OPERATIONS_CLIENT_ID
OPERATOR_TEST_USERNAME
OPERATOR_TEST_PASSWORD

BFF_SERVICE_CLIENT_ID
BFF_SERVICE_CLIENT_SECRET

SAGA_SERVICE_CLIENT_ID
SAGA_SERVICE_CLIENT_SECRET
```

Nếu một số biến không có trong `.env.local`, script dùng giá trị mặc định đã khai báo trong file `.sh`.

Token endpoint mặc định có dạng:

```text
http://127.0.0.1:8446/realms/digital-lending-mvp/protocol/openid-connect/token
```

---

## 8. Ví dụ thường dùng

### 8.1. Lấy Customer Token

```bash
CUSTOMER_TOKEN="$(./scripts/get-token.sh customer --raw)"
```

Kiểm tra biến đã có token:

```bash
echo "${CUSTOMER_TOKEN}" | awk '{ print "CUSTOMER_TOKEN length=" length($0) }'
```

---

### 8.2. Lấy Operator Token

```bash
OPERATOR_TOKEN="$(./scripts/get-token.sh operator --raw)"
```

Kiểm tra biến đã có token:

```bash
echo "${OPERATOR_TOKEN}" | awk '{ print "OPERATOR_TOKEN length=" length($0) }'
```

---

### 8.3. Lấy BFF Service Token

```bash
BFF_SERVICE_TOKEN="$(./scripts/get-token.sh service --raw)"
```

Kiểm tra biến đã có token:

```bash
echo "${BFF_SERVICE_TOKEN}" | awk '{ print "BFF_SERVICE_TOKEN length=" length($0) }'
```

---

### 8.4. Lấy Saga Service Token

```bash
SAGA_SERVICE_TOKEN="$(./scripts/get-token.sh saga-service --raw)"
```

Kiểm tra biến đã có token:

```bash
echo "${SAGA_SERVICE_TOKEN}" | awk '{ print "SAGA_SERVICE_TOKEN length=" length($0) }'
```

---

## 9. Lỗi thường gặp

### 9.1. Thiếu `.env.local`

Nếu workspace root không có `.env.local`, script sẽ báo lỗi:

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

### 9.2. Dùng `--raw` nhưng chưa cài `jq`

Nếu chạy:

```bash
./scripts/get-token.sh customer --raw
```

mà máy chưa có `jq`, script sẽ báo:

```text
ERROR: jq is required when using --raw.
```

Cách xử lý trên macOS:

```bash
brew install jq
```

---

### 9.3. Keycloak chưa chạy

Nếu Keycloak local chưa chạy hoặc token endpoint không truy cập được, `curl` sẽ lỗi.

Cách xử lý:

```bash
./scripts/start-local.sh
./scripts/health-check.sh
```

---

### 9.4. Sai client, user hoặc password

Nếu client, user hoặc password không đúng, Keycloak sẽ trả lỗi xác thực.

Cần kiểm tra lại các biến trong `.env.local`, đặc biệt là:

```text
LOCAL_CUSTOMER_CLIENT_ID
CUSTOMER_TEST_USERNAME
CUSTOMER_TEST_PASSWORD

LOCAL_OPERATIONS_CLIENT_ID
OPERATOR_TEST_USERNAME
OPERATOR_TEST_PASSWORD

BFF_SERVICE_CLIENT_ID
BFF_SERVICE_CLIENT_SECRET

SAGA_SERVICE_CLIENT_ID
SAGA_SERVICE_CLIENT_SECRET
```
