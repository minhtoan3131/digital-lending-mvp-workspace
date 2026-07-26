# `test-vs-03-document-upload.sh`

## Mục đích

Script chạy FUN-004 qua Customer HTTP, BFF và Simulator thật, sau đó đối chiếu
public response với DMS journal, PostgreSQL metadata và binary filesystem.

## Điều kiện chạy

- `.env.local` tồn tại.
- PostgreSQL và Keycloak đang UP.
- BFF và Simulator đang chạy code mới nhất.
- Customer Token có `lending.document.upload`.
- BFF Service Token có `simulator.dms.write`.
- `SIMULATOR_DMS_STORAGE_ROOT` trỏ tới host-visible directory.
- `curl`, `jq`, `uuidgen`, `awk`, `grep`, `shasum`, `find` và Docker tồn tại.

## Chạy không lưu evidence

```bash
./scripts/start-local.sh
./scripts/start-apps.sh
./scripts/test-vs-03-document-upload.sh
```

Success marker:

```text
VS_03_DOCUMENT_UPLOAD_OK
VS_03_INVALID_UPLOAD_OK
```

## Chạy và lưu evidence đã redact

```bash
VS03_EVIDENCE_DIR="evidence/VS-03-document-upload" \
  ./scripts/test-vs-03-document-upload.sh
```

Script chỉ lưu request metadata đã redact, public responses, journal theo
correlation ID, metadata an toàn, relative storage key và binary size/SHA-256.
Script không lưu token, binary hoặc absolute storage path.

## State bị thay đổi

- Simulator journal hiện tại bị reset.
- Một DMS metadata row và một final binary được tạo bởi happy path.
- Negative request không được tạo DMS side effect.

Script không tự xóa document thành công vì VS-03 chưa có delete capability.

## Script chứng minh

- HTTP 201 public contract.
- Customer ownership được lấy từ verified `cifCode`.
- Một `DMS_UPLOAD/SUCCESS`.
- `journal.operationId = response.documentId`.
- Metadata DB khớp response.
- Binary size/SHA-256 khớp response và DB.
- Không có temp file.
- Unsupported MIME trả 415 và không tạo side effect.
- Không retry upload.

## Script không chứng minh

- Virus scan, OCR hoặc content sniffing.
- Object storage production.
- Download/delete document.
- LoanApplication hoặc Saga integration.
- Distributed transaction giữa filesystem và PostgreSQL.

