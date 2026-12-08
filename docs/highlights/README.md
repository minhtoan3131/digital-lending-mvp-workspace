# Điểm kỹ thuật nổi bật

Thư mục `docs/highlights` gom các điểm kỹ thuật khó nhất của dự án. Mỗi tài liệu highlight trình bày một điểm: điều gì có thể sai, hệ thống xử lý nó thế nào, và test hoặc demo nào chứng minh cách xử lý đó chạy đúng. Trang này là mục lục của các tài liệu highlight.

Hệ thống cho vay số này phải xử lý những tình huống thường gặp khi chuyển tiền qua nhiều hệ thống: request bị gửi lại, nhiều worker tranh nhau một việc, hệ thống ngoài trả lời chậm hoặc không trả lời, một bước thành công nhưng bước sau thất bại, và người dùng cố thao tác trên dữ liệu không phải của mình.

Các tài liệu highlight độc lập với nhau, đọc theo thứ tự nào cũng được. Ba tài liệu highlight liên quan trực tiếp tới tiền của khách là [Không đoán khi không biết](unknown-outcome.md), [Saga bù trừ](saga-compensation.md) và [Idempotency](idempotency.md). Các tài liệu highlight còn lại trình bày những cơ chế mà ba tài liệu highlight này dựa vào.

Tài liệu liên quan: [Kiến trúc](../architecture.md) mô tả các thành phần ghép với nhau thế nào. [Các quyết định thiết kế](../decisions.md) giải thích vì sao chọn hướng này và những gì cố ý không làm.

## Danh sách tài liệu highlight

| Chủ đề | Bài toán | Cách giải chính |
|---|---|---|
| [Idempotency](idempotency.md) | Request gửi lại không được tạo thêm hồ sơ, giao dịch hay khoản phí. | Idempotency key theo khách hàng và loại thao tác; so nội dung bằng hash SHA-256; lưu kết quả cùng transaction với dữ liệu nghiệp vụ để phát lại. |
| [Xử lý tranh chấp](concurrency-control.md) | Nhiều worker hoặc request cùng ghi một bản ghi; worker cũ tỉnh lại ghi đè kết quả mới. | `FOR UPDATE SKIP LOCKED` để nhận việc; lease thay cho khóa dài; `UPDATE` có điều kiện; ràng buộc `UNIQUE`; optimistic locking. |
| [Không đoán khi không biết](unknown-outcome.md) | Core Banking hết thời gian chờ: không biết tiền đã chuyển hay chưa. | Ba loại kết quả trong một sealed interface; lưu mã lệnh trước khi gửi; chưa rõ thì hỏi trạng thái, không gửi lại; quá hạn thì chuyển cho người vận hành. |
| [Saga bù trừ](saga-compensation.md) | Đã thu phí nhưng Core từ chối chuyển tiền. | Lưu từng bước trước khi đi tiếp; chỉ hoàn phí khi Core từ chối dứt khoát; một mã hoàn phí cố định; chỉ báo thất bại cho khách sau khi phí đã được hoàn. |
| [Dữ liệu tự bảo vệ](data-invariants.md) | Một nhánh code lỗi, câu SQL chạy tay hay migration mới ghi ra dòng ở trạng thái không thể có. | Constructor domain từ chối trạng thái sai; `UPDATE` có điều kiện giữ thứ tự chuyển trạng thái; hơn 60 ràng buộc `CHECK` dạng "có khi và chỉ khi"; migration kiểm tra dữ liệu cũ trước khi siết luật. |
| [Bảo mật và audit](security-audit.md) | Khách thao tác trên hồ sơ người khác, client tự khai dữ liệu backend phải quyết định, token dùng sai chỗ. | Danh tính chỉ lấy từ JWT; scope riêng cho từng endpoint; Saga chỉ tin token của BFF; trả 404 khi không phải chủ hồ sơ; audit mỗi lần từ chối, ghi audit lỗi thì trả lỗi. |
| [Kiến trúc được kiểm tra tự động](architecture-rules.md) | Ranh giới kiến trúc bị phá dần qua từng commit: controller gọi thẳng repository, `@Transactional` bao quanh lời gọi Core, worker ghi vòng qua `UPDATE` có điều kiện. | Hexagonal theo từng module; hơn 90 luật ArchUnit chạy cùng unit test, trong đó có nhóm luật giữ các đảm bảo nghiệp vụ; service quan trọng tự kiểm tra transaction lúc chạy. |
| [Kiểm thử bằng lỗi có chủ đích](fault-injection.md) | Nhánh xử lý lỗi không bao giờ chạy khi phát triển; mỗi kiểu hỏng của hệ thống ngoài đòi một phản ứng khác nhau. | Phân loại lỗi thành dứt khoát, không rõ và lỗi phía mình; Simulator bật 9 loại lỗi theo ý muốn, giống lỗi thật ở chi tiết quan trọng; dashboard suy giảm có kiểm soát, thẩm định không rõ thì giao cho người. |

## Quy mô bằng chứng

Số liệu đếm từ mã nguồn tại thời điểm viết tài liệu:

| | BFF | Saga | Simulator | Tổng |
|---|---|---|---|---|
| Test method (`@Test`, `@ParameterizedTest`) | 212 | 699 | 221 | 1.132 |
| File integration test (`*IT.java`) | 24 | 62 | 38 | 124 |
| File unit test (`*Test.java`) | 17 | 51 | 16 | 84 |
| Luật ArchUnit | 18 | 56 | 19 | 93 |

Integration test chạy trên PostgreSQL thật bằng Testcontainers. Ngoài ra, database của Saga có hơn 60 ràng buộc `CHECK`, và 8 demo chạy với cả ba ứng dụng có báo cáo kết quả trong [`docs/demo`](../demo).

## Các điểm này nằm ở đâu trong luồng giải ngân

```mermaid
flowchart TD
    A["Khách xác nhận giải ngân<br/>(BFF → Saga)"] -->|"Idempotency"| B["Tạo giao dịch giải ngân"]
    B --> C["Worker nhận giao dịch"]
    C -->|"Xử lý tranh chấp"| D["Thu phí<br/>(dịch vụ phí, gRPC)"]
    D --> E["Gửi lệnh chuyển tiền<br/>(Core Banking, REST)"]
    E -->|"Core xác nhận"| F["Giải ngân thành công"]
    E -->|"Hết thời gian chờ"| G["Chưa rõ: hỏi trạng thái theo mã cũ"]
    G -->|"Core xác nhận"| F
    G -->|"Quá hạn, vẫn chưa rõ"| H["Chờ người vận hành"]
    E -->|"Core từ chối dứt khoát"| I["Hoàn phí"]
    G -->|"Core từ chối dứt khoát"| I
    I -->|"Dịch vụ phí xác nhận"| J["Giải ngân thất bại,<br/>phí đã hoàn"]

    classDef unknown fill:#fff3cd,stroke:#b8860b
    classDef saga fill:#f8d7da,stroke:#b02a37
    class G,H unknown
    class I,J saga
```

- Màu vàng: [Không đoán khi không biết](unknown-outcome.md).
- Màu đỏ: [Saga bù trừ](saga-compensation.md).
- Mọi bước do worker thực hiện đều dùng cơ chế trong [Xử lý tranh chấp](concurrency-control.md). Mọi lời gọi ra ngoài đều dùng mã thao tác cố định, như trong [Idempotency](idempotency.md).
- Bước đầu tiên, khách xác nhận giải ngân, chỉ chạy khi qua được các kiểm tra trong [Bảo mật và audit](security-audit.md): đúng token, đúng chủ hồ sơ, hợp đồng đã ký và đúng số tiền được duyệt.

## Cấu trúc mỗi tài liệu highlight

Mỗi tài liệu highlight mở đầu bằng phần **Tóm tắt** gồm vấn đề, cách giải và bằng chứng chính, mỗi ý một dòng. Sau đó là các phần theo cùng một trình tự:

1. **Vấn đề:** điều gì có thể sai, và thiệt hại cụ thể nếu nó xảy ra.
2. **Cách giải:** các quyết định thiết kế, kèm link tới code.
3. **Vì sao không làm cách đơn giản hơn:** các phương án đã cân nhắc và lý do loại.
4. **Bằng chứng:** tên các test chứng minh hành vi, và link tới file test.
5. **Giới hạn:** những gì chưa làm hoặc chỉ đúng với bản giả lập.

## Demo liên quan

Một số tình huống trên có demo trong [`docs/demo`](../demo). Mỗi demo chạy trên ba ứng dụng thật và ghi lại request, response cùng dữ liệu trong database:

| Demo | Liên quan tới |
|---|---|
| [CRM hoặc Core Banking gặp lỗi](../demo/01-dashboard-degradation.md) | Kiểm thử bằng lỗi có chủ đích |
| [Gửi lại request nộp hồ sơ](../demo/02-idempotent-submit.md) | Idempotency |
| [Thẩm định: duyệt, từ chối, xét duyệt thủ công](../demo/03-underwriting-outcomes.md) | Kiểm thử bằng lỗi có chủ đích |
| [Ký hợp đồng an toàn](../demo/04-contract-signing-security.md) | Bảo mật và audit |
| [Giải ngân: thu phí trước, chuyển tiền sau](../demo/05-disbursement.md) | Idempotency, Bảo mật và audit, Kiểm thử bằng lỗi có chủ đích |
| [Core Banking trả lời quá chậm](../demo/06-core-unknown-outcome-recovery.md) | Không đoán khi không biết, Kiểm thử bằng lỗi có chủ đích |
| [Hoàn phí khi Core Banking từ chối](../demo/07-core-rejection-fee-refund.md) | Saga bù trừ, Kiểm thử bằng lỗi có chủ đích |

Hai trường hợp chưa có demo là giao dịch quá hạn phải chờ người vận hành và tranh chấp giữa nhiều worker. Chúng được kiểm chứng bằng integration test, liệt kê ở mục Bằng chứng của tài liệu highlight tương ứng.

## Các điểm nhỏ khác

Những điểm dưới đây không đủ lớn để thành một tài liệu highlight riêng, nhưng cũng là một phần của cách hệ thống tự bảo vệ:

- **Cấu hình sai thì ứng dụng không khởi động.** Lúc khởi động, Saga kiểm tra lease dài hơn lời gọi chậm nhất cộng khoảng an toàn, và hạn chờ người vận hành dài hơn lease lẫn chu kỳ hỏi lại Core ([`DisbursementProviderConfigurationValidator`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/DisbursementProviderConfigurationValidator.java), [`DisbursementWorkerProperties`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerProperties.java)).
- **Correlation ID đi theo cả việc chạy nền.** Saga lưu correlation ID cùng tiến trình thẩm định và giao dịch giải ngân, nên lời gọi do worker thực hiện vài phút sau vẫn lần ra được request gốc của khách ([Kiến trúc](../architecture.md#theo-dõi-một-request-qua-các-ứng-dụng)).
- **Worker ngừng nhận việc khi ứng dụng tắt.** Việc đang làm được làm nốt. Nếu không kịp, worker khác nhận lại sau khi lease hết hạn ([`DisbursementWorker`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorker.java)).
- **File chứng từ được chuyển dạng stream.** BFF không đọc cả file vào bộ nhớ mà chuyển thẳng sang kho chứng từ, và lấy token dịch vụ trước khi mở stream ([`DmsDocumentStorageAdapter`](../../lending-bff-gateway/src/main/java/com/digitalbank/lending/bff/document/adapter/out/dms/DmsDocumentStorageAdapter.java)).
- **Ranh giới database được cưỡng chế.** Mỗi database có user sở hữu riêng, và quyền kết nối của các user khác bị thu hồi. Saga không thể kết nối vào database của Simulator ([`001-create-local-databases.sh`](../../infrastructure/postgres/001-create-local-databases.sh)).
