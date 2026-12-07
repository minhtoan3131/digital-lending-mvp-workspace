# Các quyết định thiết kế

Khi khách xác nhận giải ngân, API có thể trả `202 Accepted` dù tiền chưa vào tài khoản. Từ lúc đó, Saga phải nhớ công việc đã nhận, xác định tiền đã chuyển hay chưa và chỉ báo kết quả mà hệ thống có bằng chứng. Sơ đồ các ứng dụng và vòng đời hồ sơ nằm trong [tài liệu kiến trúc](architecture.md).

## Ai quyết định khách được thao tác trên hồ sơ nào?

BFF xác thực người gọi bằng token do Keycloak cấp và kiểm tra quyền gọi API. Khi gọi Saga, BFF dùng token dịch vụ và chuyển danh tính khách đã xác thực. Saga kiểm tra quyền sở hữu hồ sơ, trạng thái hợp đồng và số tiền được duyệt ngay tại nơi lưu dữ liệu. Số tiền trong yêu cầu xác nhận chỉ dùng để đối chiếu. Nếu BFF cũng quyết định dựa trên một bản sao của hồ sơ, quyết định đó có thể đã cũ khi yêu cầu đến Saga.

Khách đọc hồ sơ của người khác nhận cùng lỗi `404 RESOURCE_NOT_FOUND` như khi hồ sơ không tồn tại. Bên trong, Saga phân biệt được hai trường hợp và ghi sự kiện vi phạm quyền sở hữu. Với các lần từ chối bắt buộc lưu dấu vết, Saga ghi sự kiện bảo mật (audit) trong một giao dịch riêng trước khi trả lỗi. Nếu ghi audit thất bại, API trả `500`. Đánh đổi ở đây là khả năng trả lỗi nghiệp vụ phụ thuộc vào việc lưu được bằng chứng của lần từ chối. [Bảo mật và audit](highlights/security-audit.md) · [Demo ký hợp đồng](demo/04-contract-signing-security.md#kết-luận)

## Vì sao Saga chịu trách nhiệm chống gửi trùng?

Giả sử Saga đã nhận lệnh xác nhận giải ngân nhưng khách mất kết nối trước khi nhận `202 Accepted`. Lúc khách gửi lại, hồ sơ đã sang `DISBURSING`. Nếu chỉ xét trạng thái hiện tại, hệ thống sẽ từ chối chính lệnh mà nó vừa chấp nhận.

Client gửi lại cùng `X-Idempotency-Key`. BFF chuyển khóa đó đến Saga. Saga lưu kết quả của lệnh trong cùng giao dịch database với việc tạo giao dịch giải ngân và đổi trạng thái hồ sơ. Cùng khách, cùng thao tác, cùng khóa và cùng nội dung thì Saga trả lại kết quả đã lưu. Dùng lại khóa nhưng đổi số tiền thì nhận `409`. Đặt bản ghi chống trùng ở BFF sẽ tạo thêm một nơi phải đồng bộ với quyết định đã commit ở Saga. [Test gửi lại yêu cầu sau khi hồ sơ đổi trạng thái](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementIT.java)

Ba loại mã phục vụ ba câu hỏi khác nhau. `X-Idempotency-Key` xác định khách có đang gửi lại một lệnh cũ hay không. `X-Correlation-ID` giúp lần theo yêu cầu qua các ứng dụng. Còn `core_trace_no` do Saga lưu trước khi chuyển tiền để có thể hỏi Core về đúng giao dịch, kể cả khi mất phản hồi. [Cơ chế chống trùng](highlights/idempotency.md)

## Vì sao một nơi điều phối cả thu phí, chuyển tiền và hoàn phí?

Saga chỉ gửi lệnh chuyển tiền sau khi đã ghi nhận thu phí thành công (`FEE_COLLECTED`). Nếu chuyển tiền trước, một lần thu phí thất bại sẽ để lại khoản phí phải truy thu sau giải ngân. Thu phí trước tránh phát sinh việc truy thu trong luồng này, đồng thời tạo nghĩa vụ hoàn lại khoản phí nếu Core Banking xác nhận từ chối chuyển tiền.

Nếu quyết định hoàn phí chỉ nằm trong bộ nhớ của tiến trình vừa nhận phản hồi, việc tiến trình dừng có thể khiến khoản phí bị bỏ quên.

Saga lưu bước đang thực hiện trong `disbursement_transaction`. Khi Core xác nhận từ chối, Saga ghi `FEE_REFUNDING` để một worker có thể tiếp tục việc hoàn phí. Chỉ sau khi dịch vụ phí xác nhận đã hoàn, Saga mới ghi giao dịch `FAILED` và hồ sơ `DISBURSEMENT_FAILED` trong cùng một lần commit. Khách có thể thấy `DISBURSING` thêm một thời gian dù Core đã từ chối. Đó là khoảng thời gian hệ thống còn phải xử lý tiền của khách. [Cơ chế bù trừ](highlights/saga-compensation.md) · [Kết quả demo hoàn phí](demo/07-core-rejection-fee-refund.md#kết-luận)

## Vì sao worker nhận việc trực tiếp từ PostgreSQL?

Lúc tiếp nhận yêu cầu giải ngân, Saga tạo bản ghi giao dịch và chuyển hồ sơ sang `DISBURSING` trong cùng một transaction (giao dịch database). Chính bản ghi đó là việc worker cần xử lý. Nếu phải gửi thêm một thông báo qua hàng đợi, hệ thống sẽ phải giải quyết cả trường hợp database đã commit nhưng thông báo chưa đến nơi.

Worker đọc trực tiếp bản ghi đã commit nên luồng này không cần thêm bước phát sự kiện. Nếu sau này một hệ thống khác phải nhận thông báo qua Kafka hoặc một hệ thống chuyển thông điệp khác, khi đó mới cần xem xét *transactional outbox*: lưu sự kiện cần phát cùng giao dịch với thay đổi nghiệp vụ, rồi chuyển sự kiện đi sau.

Worker quét các giao dịch đến hạn. `FOR UPDATE SKIP LOCKED` cho phép một worker bỏ qua dòng đang bị worker khác khóa. Sau khi nhận việc, worker giữ quyền xử lý trong một khoảng thời gian gọi là *lease*. Nếu worker dừng, worker khác có thể nhận lại khi lease hết hạn. Chi phí là database vẫn nhận truy vấn lúc rảnh và công việc mới có thể phải chờ lượt quét kế tiếp. [Cơ chế nhận việc](highlights/concurrency-control.md) · [Test hai worker cùng nhận việc](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionClaimConcurrencyIT.java)

## Nếu worker dừng giữa một lời gọi, thao tác nào được phép thử lại?

Giữ khóa database trong lúc chờ mạng sẽ chiếm kết nối mà vẫn không thể hoàn tác khoản tiền hệ thống ngoài đã ghi. Saga gọi dịch vụ phí và Core bên ngoài transaction. Vì vậy có thể xảy ra tình huống phía nhận đã xử lý xong nhưng Saga chưa kịp lưu kết quả. Cách phục hồi phụ thuộc vào hợp đồng của từng thao tác.

| Tình huống | Lần xử lý tiếp theo | Cơ sở để làm vậy |
|---|---|---|
| Chưa rõ kết quả thu phí hoặc hoàn phí, còn được phép thử lại | Gửi lại yêu cầu với mã thao tác đã lưu | Dịch vụ phí giả lập nhận diện yêu cầu trùng theo mã và trả lại kết quả đã ghi. |
| Đã ghi dấu gửi lệnh chuyển tiền, chưa rõ kết quả | Tra trạng thái bằng `core_trace_no` cũ | Core có thể đã chuyển tiền dù Saga chưa nhận phản hồi. |
| Core xác nhận đã chuyển | Ghi hoàn tất giao dịch và cập nhật hồ sơ | Core đã cung cấp kết quả của đúng lệnh chuyển tiền. |
| Core xác nhận từ chối sau khi phí đã thu | Chuyển sang bước hoàn phí | Saga đã có căn cứ để bù trừ khoản phí. |

Saga lưu dấu gửi **trước** khi gọi Core. Nếu worker dừng đúng giữa hai bước, Core có thể chưa từng nhận lệnh. Worker tiếp theo vẫn chỉ tra trạng thái. Khi quá hạn mà kết quả vẫn chưa rõ, Saga giữ hồ sơ ở `DISBURSING` và gắn cờ chờ người vận hành. Hệ thống chấp nhận một giao dịch cần đối soát thủ công để tránh rủi ro chuyển tiền lần hai. [Chặn thao tác trùng](highlights/idempotency.md) · [Xử lý kết quả chưa rõ](highlights/unknown-outcome.md)

## Vì sao kiểm thử trên PostgreSQL thật và đối chiếu ở phía nhận lệnh?

Hai worker có thể cùng chọn một giao dịch. Một lỗi xảy ra lúc lưu kết quả cũng có thể khiến toàn bộ giao dịch database phải hoàn tác. Test tích hợp dùng Testcontainers để chạy PostgreSQL thật, nhờ đó kiểm tra được khóa dòng, ràng buộc duy nhất và kết quả sau rollback trên cùng loại database mà ứng dụng sử dụng. Chi phí là các test này cần Docker. [Test tranh chấp khi xác nhận giải ngân](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementConcurrencyIT.java) · [Test rollback](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementRollbackIT.java)

Một câu hỏi khác chỉ phía nhận lệnh mới trả lời được: Core đã nhận bao nhiêu lệnh chuyển tiền? Dự án chọn một Simulator có trạng thái riêng để nhiều lời gọi liên tiếp cùng tác động lên một giao dịch. Với WireMock, dự án vẫn phải mô hình hóa việc lưu giao dịch, tra cứu lại theo mã và ghi nhận số lần gọi. Đánh đổi của lựa chọn này là phải duy trì thêm một ứng dụng và schema database.

Trong demo Core trả lời chậm, Simulator ghi giao dịch trước khi trì hoãn phản hồi. Nhật ký phía nhận ghi **một lệnh chuyển tiền và một lần tra trạng thái** với cùng mã thao tác. Đây là bằng chứng cho cách Saga phục hồi với hợp đồng đang giả lập. Khi tích hợp thực tế, cần xác nhận Core hỗ trợ tra cứu theo mã của bên gửi và dịch vụ phí nhận diện được yêu cầu trùng. [Kết quả demo Core trả lời chậm](demo/06-core-unknown-outcome-recovery.md#kết-luận) · [Thiết kế Simulator](highlights/fault-injection.md)

## Vì sao ba ứng dụng giữ mã nguồn và mô hình dữ liệu riêng?

BFF, Saga và Simulator nằm cùng repo nhưng mỗi ứng dụng có bản build riêng. Chia sẻ một thư viện Java chứa các lớp request và response sẽ giảm mã lặp, nhưng thay đổi thư viện có thể buộc cả bên gọi lẫn bên nhận nâng phiên bản cùng lúc. Dự án chấp nhận duy trì phần ánh xạ dữ liệu ở mỗi phía để từng ứng dụng có thể thay đổi mô hình nội bộ độc lập.

Điều hai phía phải giữ tương thích là hợp đồng qua mạng. BFF gọi Saga qua REST. Saga dùng gRPC cho dịch vụ phí và bộ quy tắc thẩm định, dùng REST khi gửi lệnh chuyển tiền hoặc hỏi trạng thái Core. Các adapter chuyển dữ liệu từ hợp đồng đó sang kiểu nghiệp vụ của từng ứng dụng. [Sơ đồ tích hợp](architecture.md) · [Quy tắc phụ thuộc được kiểm tra bằng ArchUnit](highlights/architecture-rules.md)
