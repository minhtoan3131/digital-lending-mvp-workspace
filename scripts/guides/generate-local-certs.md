# `generate-local-certs.sh`

## 1. Mục đích

`generate-local-certs.sh` dùng để sinh certificate phục vụ môi trường local development của MVP.

Script tạo:

```text id="xyu4bs"
Local CA
Server private key
Server CSR
Server certificate
OpenSSL config
```

Certificate này chỉ dùng để chuẩn bị nền tảng TLS local cho các service như BFF, Saga, Simulator hoặc Keycloak khi cần cấu hình HTTPS/TLS ở các giai đoạn sau.

Hiện tại certificate chỉ là hạ tầng local được chuẩn bị sẵn. Chưa có nghĩa là toàn bộ application đã bắt buộc chạy HTTPS/TLS.

---

## 2. Vị trí file

```text id="u33ndr"
scripts/generate-local-certs.sh
```

Chạy từ workspace root:

```bash id="kxpj9s"
./scripts/generate-local-certs.sh
```

---

## 3. Output được sinh ra ở đâu?

Script sinh file vào thư mục:

```text id="qe6kx1"
infrastructure/certs/generated/
```

Các file chính:

```text id="egpbio"
local-ca.key
→ Private key của local CA.

local-ca.crt
→ Certificate của local CA.

local-server.key
→ Private key của server certificate.

local-server.csr
→ Certificate Signing Request của server certificate.

local-server.crt
→ Server certificate đã được ký bởi local CA.

local-server-openssl.cnf
→ OpenSSL config dùng để sinh CSR và SAN.
```

---

## 4. Hostname/IP được certificate hỗ trợ

Server certificate được sinh với SAN cho:

```text id="p64mha"
localhost
bff.local
saga.local
simulator.local
keycloak.local
127.0.0.1
```

Điều này giúp certificate có thể dùng cho các local hostname dự kiến của MVP.

Nếu sau này thêm hostname local mới, cần cập nhật phần `subjectAltName` trong script rồi sinh lại certificate.

---

## 5. Cú pháp sử dụng

```bash id="xfn8kw"
./scripts/generate-local-certs.sh
```

Script hiện không nhận tham số.

---

## 6. Output thành công

Khi chạy thành công, terminal sẽ có dạng:

```text id="vabjvc"
Generating local CA...
Generating local server key and CSR...
Signing local server certificate...
LOCAL_CERTS_READY
CA certificate:     infrastructure/certs/generated/local-ca.crt
Server certificate: infrastructure/certs/generated/local-server.crt
Server key:         infrastructure/certs/generated/local-server.key

These files are for local development only.
Do not commit generated private keys or certificates.
```

Dòng quan trọng nhất là:

```text id="hxcra0"
LOCAL_CERTS_READY
```

Nếu thấy dòng này, certificate local đã được sinh thành công.

---

## 7. Điều kiện cần có trước khi chạy

Cần có `openssl` trên máy.

Kiểm tra:

```bash id="v3txqg"
openssl version
```

Nếu máy chưa có `openssl`, script sẽ báo:

```text id="lvwffs"
ERROR: openssl is required but not found.
```

Trên macOS, thường `openssl` đã có sẵn. Nếu cần cài bản riêng qua Homebrew:

```bash id="v9nghs"
brew install openssl
```

---

## 8. Quyền file sau khi sinh

Script tự đặt quyền file như sau:

```text id="zxc1xi"
local-ca.key
local-server.key
→ chmod 600

local-ca.crt
local-server.crt
→ chmod 644
```

Ý nghĩa:

```text id="weujaw"
Private key chỉ nên cho user hiện tại đọc/ghi.

Certificate public có thể cho process khác đọc để cấu hình trust hoặc mount vào container local.
```

---

## 9. Có được commit các file generated không?

Không nên commit các file trong:

```text id="txj2th"
infrastructure/certs/generated/
```

Đặc biệt không được commit:

```text id="o39mhr"
local-ca.key
local-server.key
```

Đây là private key local. Dù chỉ dùng cho local development, vẫn không nên đưa vào Git.

Nên bảo đảm `.gitignore` đã loại trừ:

```gitignore id="svfj89"
infrastructure/certs/generated/
```

hoặc tối thiểu:

```gitignore id="eypq5l"
infrastructure/certs/generated/*.key
infrastructure/certs/generated/*.crt
infrastructure/certs/generated/*.csr
infrastructure/certs/generated/*.srl
infrastructure/certs/generated/*.cnf
```

---

## 10. Khi nào cần chạy script này?

Chạy script này khi:

```text id="r3zhn9"
Chưa có thư mục infrastructure/certs/generated/.
Cần sinh lại certificate local.
Đã xóa certificate generated.
Đã thay đổi danh sách hostname local.
Cần chuẩn bị certificate để mount vào container hoặc cấu hình TLS local sau này.
```

Không cần chạy script này mỗi lần start môi trường local.

---

## 11. Lưu ý quan trọng

Certificate này chỉ phục vụ local development.

Ở trạng thái hiện tại của dự án:

```text id="tr9uft"
Certificate đã được sinh/chuẩn bị.
Chưa ép Keycloak, BFF, Saga hoặc Simulator dùng HTTPS/TLS thật.
Chưa cấu hình keystore/truststore.
Chưa mount certificate vào container.
```

Các phần như cấu hình HTTPS thật, truststore, mTLS hoặc service-to-service security đầy đủ thuộc các giai đoạn triển khai sau.

---

## 12. Tóm tắt nhanh

Chạy:

```bash id="nlui5j"
./scripts/generate-local-certs.sh
```

Kết quả mong đợi:

```text id="hyyc4e"
LOCAL_CERTS_READY
```

Output nằm tại:

```text id="lpf3kw"
infrastructure/certs/generated/
```

Không commit:

```text id="lhc3e0"
local-ca.key
local-server.key
```
