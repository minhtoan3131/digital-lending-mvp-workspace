# test-vs-06-contract-signing.sh

## 1. Mục đích

Script gửi yêu cầu đọc hồ sơ và ký hợp đồng qua API công khai của BFF, sau đó
BFF gọi Saga thật. Yêu cầu sử dụng token khách hàng do Keycloak cấp.

Script kiểm tra trạng thái PostgreSQL, gửi lại yêu cầu ký cùng phiên bản,
quyền sở hữu hồ sơ, các trường hợp bị từ chối, hai yêu cầu HTTP gửi gần nhau,
correlation ID (mã liên kết các bước xử lý) và việc đọc/ký không gọi Simulator.

Đây là công cụ nghiệm thu trên môi trường local, không phải cơ chế OTP dùng
cho production.

## 2. Điều kiện trước khi chạy

- Chạy từ thư mục gốc của workspace trên macOS, có Docker Desktop và Java 21.
- Khởi động PostgreSQL, Redis, Keycloak, Simulator, Saga và BFF.
- Dùng các file log chuẩn được tạo bởi `scripts/start-apps.sh`.
- Hoàn thành W6 và áp dụng migration Flyway V5.
- Gán hai scope (quyền truy cập) `lending.application.read` và
  `lending.contract.sign` với loại Default cho `local-customer-cli`.
- Tạo khách hàng B local, `customer-user-002`, có thuộc tính CIF và tài khoản.
- Đặt profile Simulator là `NONE`; chờ các công việc xét duyệt khác hoàn tất.
- Chạy nghiệm thu VS-05 trước và cung cấp thư mục bằng chứng của lần chạy mới đó.
- Dùng mã OTP giả lập gồm sáu chữ số, khớp cấu hình Saga local đang chạy.
  Không bật chế độ in từng lệnh shell khi thực thi, chẳng hạn `set -x`.

## 3. Cách chạy

```bash
bash scripts/test-vs-06-contract-signing.sh \
  evidence/VS-05-underwriting/<fresh-run> \
  evidence/VS-06-application-query-and-contract-signing/<new-run>
```

Thay `<fresh-run>` và `<new-run>` bằng tên thư mục thực tế, bỏ cả dấu `<` và `>`.
Thư mục đầu vào phải tồn tại; thư mục đầu ra chưa được tồn tại.

Script yêu cầu nhập OTP nhưng không hiển thị mã khi bạn gõ. Nó dùng công cụ
lấy token hiện có cho khách hàng A và đăng nhập Keycloak riêng cho khách hàng B.

Khách hàng B mặc định dùng mật khẩu giả lập local. Có thể cấu hình riêng bằng
hai biến môi trường `VS06_CUSTOMER_B_USERNAME` và `VS06_CUSTOMER_B_PASSWORD`.
Không lưu các giá trị này vào bằng chứng và không commit `.env.local`.

## 4. Những thay đổi khi chạy

Script ký một hồ sơ đã được duyệt từ lần chạy VS-05 được cung cấp. Sau đó,
script nộp và ký thêm hai hồ sơ mới đã được duyệt để kiểm tra các yêu cầu HTTP
gửi gần nhau. Các bản ghi được giữ lại trong PostgreSQL local.

Script không xóa bản ghi, thay đổi profile gây lỗi, xóa nhật ký gọi Simulator
hoặc thay đổi cấu hình Keycloak.

Bước chuẩn bị VS-05 có thay đổi riêng: nó thay đổi profile gây lỗi local và
xóa nhật ký gọi Simulator giữa các tình huống. Không chạy đồng thời các công
cụ nghiệm thu dùng chung môi trường này.

## 5. Bằng chứng và cách xử lý khi có lỗi

Khi thành công, script kết thúc bằng `VS_06_SERVICE_ACCEPTANCE_OK`. Chỉ các
file bằng chứng đã được kiểm tra không chứa dữ liệu nhạy cảm mới được xuất
vào thư mục đầu ra.

Phản hồi gốc, cấu hình xác thực và các file request chứa OTP chỉ nằm trong
thư mục tạm riêng tư. Chúng được xóa khi script thoát bình thường.

Trong bằng chứng GET, giá trị `loanPurpose` được che. Trong bằng chứng request,
OTP được thay bằng `REDACTED`. Không dùng request đã che mã này để gọi API thật.

Nếu một tình huống lỗi, kiểm tra API và trạng thái liên quan mà không in token
hoặc OTP. Không chạy lại trên hồ sơ đã ký. Hãy chuẩn bị một lần chạy VS-05 mới
và chọn thư mục đầu ra mới.

Hai yêu cầu HTTP gửi gần nhau chưa chứng minh chúng cùng đến đúng điểm tranh
chấp cập nhật. Cần giữ kết quả test W6 có điểm đồng bộ giữa các yêu cầu và test
rollback (hoàn tác giao dịch khi có lỗi) trên PostgreSQL làm bằng chứng bổ sung.

Kết quả test Maven và README cuối cùng được thu thập riêng, không do script
này tạo ra.
