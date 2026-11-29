# test-vs-10-core-unknown-outcome.sh

## 1. Mục đích

Kiểm việc phục hồi khi Core đã hạch toán nhưng Saga không nhận được phản hồi, qua BFF, Saga, Simulator, Keycloak và
PostgreSQL thật. Saga bị tắt đột ngột rồi bật lại giữa lúc mất phản hồi và lúc hỏi trạng thái.

## 2. Điều kiện trước khi chạy

- Chạy từ gốc workspace; có `.env.local`, Docker, `jq`, `lsof`.
- Ba application đang chạy, được bật bằng `scripts/start-apps.sh`.
- Saga có migration V10, Simulator có V7.
- Realm cấp được cho Saga scope `simulator.fee.invoke`, `simulator.core.disburse`, `simulator.core.status.read`;
  khách hàng có scope `lending.disbursement.confirm`.
- Không còn phiếu giải ngân `INIT`, `FEE_COLLECTED` và công việc thẩm định chưa xong.

## 3. Cách chạy

    bash scripts/test-vs-10-core-unknown-outcome.sh

Nhập mã OTP giả lập của Saga local khi được hỏi (mã không hiện ra). Không bật `set -x`. Mỗi lần đổi fault
profile mất thêm một lúc vì chạy Maven.

## 4. Các bước và điều cần thấy

| Dòng in ra | Điều cần thấy |
|---|---|
| `STEP preflight` | Qua được bước này: môi trường đủ điều kiện |
| `STEP submit, approve, sign` | Có một hồ sơ đã duyệt và đã ký |
| `STEP confirm ...` | API xác nhận giải ngân trả `202` |
| `STEP wait for the unknown result` | Phiếu thành `CORE_TIMEOUT_UNKNOWN` |
| `STEP kill the Saga` | Cổng Saga đóng |
| `BEFORE_RESTART ...` | Saga chưa rõ, Core đã `BOOKED` |
| `STEP turn off ...` | `APP_READY app=lending-saga-orchestrator` |
| `AFTER_RESTART ...` | Phiếu `COMPLETED`, hồ sơ `DISBURSED` |
| `journal ...` | `CORE_POST` đúng một dòng; `CORE_STATUS_GET` cùng mã chuyển tiền |
| `CORE_RECOVERY_OK ...` | `corePost=1`, `coreStatusGet` từ 1 trở lên |

## 5. Những thay đổi khi chạy

- Tạo một hồ sơ mới và giữ lại. Không xóa bản ghi hay journal.
- **Tắt đột ngột (`kill -9`) Saga local một lần rồi bật lại** bằng `start-apps.sh`. File log của Saga bị ghi mới.
- Đổi fault profile của Simulator, trả về `NONE` khi thoát.
- Không chạy cùng lúc với script khác dùng chung môi trường này.

## 6. Khi lỗi

Lỗi in ra một dòng `ERROR:` ở điều kiện đầu tiên không đạt.

| Thông báo | Cách xử lý |
|---|---|
| `WARNING: The Saga may be down` | Chạy `bash scripts/start-apps.sh` |
| `The status was checked before the Saga stopped` | Máy chậm, lỡ cửa sổ 5 giây. Bật lại Saga rồi chạy lại script |
| `Keycloak did not grant the Saga scope` | Realm local cũ: thêm scope qua Admin Console cho client của Saga |
| `Unfinished disbursement work exists` | Chờ worker xử lý xong phiếu cũ rồi chạy lại |
