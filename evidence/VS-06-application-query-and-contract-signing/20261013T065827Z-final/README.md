# Bằng chứng nghiệm thu đọc hồ sơ và ký hợp đồng

## Lần chạy

- Thư mục: `20261013T065827Z-final`
- Commit source: `334664b95587541b178c63cad5169e37fce384a7`
- Source tại thời điểm chạy: `clean`
- Bộ chuẩn bị VS-05: `evidence/VS-05-underwriting/20261013T065827Z-final`
- Môi trường: local, BFF/Saga HTTP thật, PostgreSQL và Keycloak.
- OTP: mã giả lập có cấu hình; không lưu giá trị trong bộ bằng chứng.

## Kết quả và nguồn đối chiếu

| Nội dung | Nguồn |
| --- | --- |
| Các tình huống service đạt | service-integration-summary.txt |
| Đọc trước/sau ký không ghi dữ liệu | read-before/read-after response và DB snapshot |
| Ký lần đầu, version chỉ tăng một lần | first-sign response và before/after DB |
| Gửi lại cùng phiên bản không đổi kết quả | same-version-replay response và replay-after-db.json |
| Sai chủ sở hữu và mã không tồn tại | owner/missing read/sign response |
| Sai OTP, trường lạ, trạng thái không được ký | Các negative response và kiểm tra của script |
| Hai yêu cầu HTTP gửi gần nhau | race-same/race-different response và DB snapshot |
| Tranh chấp có điểm đồng bộ đạt ba lần | concurrency-stability-summary.txt |
| Hồi quy của ba module | test-results-summary.txt; build-all.sh đã đạt |
| Kiểm tra dữ liệu nhạy cảm của script | sensitive-data-scan.txt |

## Giới hạn và riêng tư

- Phản hồi GET trong bằng chứng che loanPurpose bằng REDACTED.
- Request bằng chứng che OTP; không dùng nó để gọi API thật.
- Hai yêu cầu HTTP gửi gần nhau không thay thế test có điểm đồng bộ.
- Các phân vùng scope, timeout, rollback và lỗi provider được kiểm tra
  trong các suite tự động, không phải tất cả đều được gây lỗi trên service local.
- Tổng số test bị bỏ qua: 1. Các test này không được tính là đã đạt.
- Không đính kèm raw log, raw XML report, token, mật khẩu hoặc request chứa OTP.
