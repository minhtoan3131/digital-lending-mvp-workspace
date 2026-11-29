# test-vs-09-disbursement.sh

## 1. Mục đích

Kiểm hai kết cục của giải ngân qua BFF, Saga, Simulator, Keycloak và PostgreSQL thật:

- `booked`: thu phí một lần, Core hạch toán một lần, hồ sơ `DISBURSED`.
- `feeDeclined`: Fee từ chối, Core không bị gọi, hồ sơ `DISBURSEMENT_FAILED`.

## 2. Điều kiện trước khi chạy

- Chạy từ gốc workspace; có `.env.local`, Docker, `jq`.
- Ba application đang chạy qua `scripts/start-apps.sh`.
- Saga có migration V9, Simulator có V7.
- Realm cấp được cho Saga scope `simulator.fee.invoke`, `simulator.core.disburse`; khách hàng có scope
  `lending.disbursement.confirm`.
- Không còn phiếu giải ngân `INIT`, `FEE_COLLECTED` và công việc thẩm định chưa xong.

## 3. Cách chạy

    bash scripts/test-vs-09-disbursement.sh

Nhập mã OTP giả lập của Saga local khi được hỏi (mã không hiện ra). Không bật `set -x`.

## 4. Những thay đổi khi chạy

Tạo hai hồ sơ mới và giữ lại. Đổi fault profile của Simulator, trả về `NONE` khi thoát. Không xóa bản ghi hay
journal. Không chạy cùng lúc với script khác dùng chung môi trường này.

## 5. Kết quả

Thành công khi dòng cuối là `VS_09_DISBURSEMENT_OK scenarios=2`. Lỗi in ra một dòng `ERROR:` ở điều kiện đầu tiên
không đạt.
