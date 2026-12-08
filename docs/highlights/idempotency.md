# Idempotency: gửi lại bao nhiêu lần cũng chỉ thực hiện một lần

**Tóm tắt**

- **Vấn đề:** client, worker hay chính Saga gửi lại một lệnh khi không biết lần trước đã thành công chưa. Nếu mỗi lần gửi lại là một lệnh mới, khách có thể có hai hồ sơ hoặc bị trừ phí hai lần.
- **Cách giải:** mỗi lệnh mang một mã do bên gửi tạo một lần. Bên nhận lưu mã cùng kết quả trong cùng transaction với dữ liệu nghiệp vụ, và ràng buộc `UNIQUE` bảo đảm mỗi mã chỉ được thực hiện một lần.
- **Bằng chứng:** [Demo 02](../demo/02-idempotent-submit.md): gửi lại đúng request, dùng lại key với nội dung khác, và 5 request cùng key gửi đồng thời. Chỉ một hồ sơ được tạo.

## Vấn đề

Trong hệ thống nhiều service, gửi lại request là chuyện bình thường. Client hết thời gian chờ nên gửi lại. Người dùng bấm hai lần. Worker chết giữa chừng và worker khác làm lại bước đó. Bên gửi thường không biết lần trước đã thành công hay chưa.

Nếu mỗi lần gửi lại đều được thực hiện như một lệnh mới, khách hàng có thể gặp các hậu quả sau:

- hai hồ sơ vay giống hệt nhau;
- hai giao dịch giải ngân cho cùng một hồ sơ;
- bị trừ phí hai lần;
- được hoàn phí hai lần.

Với hệ thống chuyển tiền, lỗi kiểu này không thể sửa bằng cách "thử lại cho đến khi được".

Idempotency nghĩa là gửi cùng một lệnh nhiều lần cho kết quả giống như gửi một lần.

## Cách giải

Mỗi lệnh có một **mã định danh do bên gửi tạo ra một lần và dùng lại ở mọi lần gửi lại**. Bên nhận lưu mã đó cùng kết quả và dùng ràng buộc của database để chắc chắn mỗi mã chỉ được thực hiện một lần. Hệ thống áp dụng cách này ở mọi chặng có thay đổi dữ liệu:

| Chặng | Mã định danh | Bên nhận chặn trùng bằng |
|---|---|---|
| Client → BFF → Saga: nộp hồ sơ, xác nhận giải ngân | Header `X-Idempotency-Key` do client tạo | Bảng `idempotency_record`, `UNIQUE (principal_id, operation_type, idempotency_key)` |
| Saga → hệ thống phí: thu phí (gRPC) | `fee_operation_id`, tạo một lần khi lập giao dịch giải ngân | `ON CONFLICT (fee_operation_id) DO NOTHING` |
| Saga → hệ thống phí: hoàn phí (gRPC) | `refund_operation_id`, tạo một lần khi Core từ chối | Khóa chính là mã hoàn phí, kèm `UNIQUE (fee_operation_id)` để một khoản phí chỉ được hoàn một lần |
| Saga → Core Banking: chuyển tiền | `coreTraceNo`, lưu vào database **trước** khi gửi | `ON CONFLICT (client_transaction_ref) DO NOTHING` |

Ở chặng hệ thống phí và Core, phía nhận là hệ thống giả lập trong dự án. Nó đóng vai một hệ thống ngân hàng có hỗ trợ idempotency, để phía Saga được kiểm thử với hành vi đó.

**Ở API nhận request từ client**, Saga phân biệt ba trường hợp khi gặp một key đã dùng:

| Request đến với key đã có | Kết quả |
|---|---|
| Cùng nội dung, lần trước đã xong | Trả lại đúng kết quả cũ (HTTP 202, header `X-Idempotency-Replayed: true`). Không tạo gì mới. |
| Khác nội dung | HTTP 409 `IDEMPOTENCY_PAYLOAD_CONFLICT`. Dữ liệu cũ giữ nguyên. |
| Hai request cùng key đến đồng thời | Ràng buộc `UNIQUE` chọn một bên thắng. Bên thua nhận lại kết quả của bên thắng. |

Các điểm chi tiết:

- **"Cùng nội dung" được so bằng hash SHA-256** của dạng chuẩn hóa của request: các trường được ghi theo thứ tự cố định, tài liệu đính kèm được sắp theo ID. Hash không tính danh tính người gọi, key, correlation id, token hay thời gian, nên cùng một lệnh luôn ra cùng một hash.
- **Key thuộc về từng khách hàng và từng loại thao tác.** Hai khách hàng tình cờ dùng cùng một key vẫn có hai hồ sơ riêng. Cùng một key dùng cho hai loại thao tác khác nhau thì không xung đột.
- **Kết quả được lưu cùng transaction với dữ liệu nghiệp vụ.** Việc ghi bản ghi idempotency, tạo hồ sơ và lưu kết quả để phát lại diễn ra trong một transaction database. Lỗi giữa chừng thì không còn lại gì, không có chuyện đã tạo hồ sơ mà mất kết quả để phát lại. Gửi lại sau một lần lỗi sẽ được xử lý như lần đầu.
- **BFF chặn sớm.** Request thiếu key hoặc key sai định dạng bị BFF từ chối ngay, không gọi sang Saga.
- **Với Core, không gửi lại lệnh chuyển tiền.** Có mã cố định nhưng Saga vẫn không dựa vào việc Core chặn trùng: khi bị gián đoạn, Saga chỉ hỏi trạng thái theo `coreTraceNo` đã lưu. Chặn trùng ở phía Core chỉ là lớp phòng thủ thứ hai, cho trường hợp lệnh cũ đến muộn. Chi tiết ở [Không đoán khi không biết](unknown-outcome.md).

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Kiểm tra "đã có hồ sơ giống vậy chưa" rồi mới tạo | Hai request đồng thời cùng thấy "chưa có" nên đều tạo. Ngoài ra không có tiêu chí rõ ràng thế nào là "giống". |
| Server tự sinh mã cho mỗi request | Mỗi lần gửi lại có một mã mới, nên server không nhận ra đó là cùng một lệnh. Mã phải do bên gửi tạo và giữ. |
| Chỉ lưu key, không lưu hash nội dung | Client dùng lại key cũ cho một lệnh khác (ví dụ đổi số tiền vay) sẽ nhận nhầm kết quả của lệnh cũ mà không biết. |
| Tạo mã thu phí hoặc hoàn phí mới ở mỗi lần thử lại | Lần trước có thể đã thành công nhưng mất câu trả lời. Mã mới làm hệ thống phí tưởng là lệnh mới, khách bị trừ hoặc được hoàn hai lần. |
| Tự động gửi lại lệnh chuyển tiền khi timeout | Timeout không có nghĩa là thất bại. Gửi lại mà không có mã cố định có thể chuyển tiền hai lần. |

## Bằng chứng

Các integration test chạy trên PostgreSQL thật bằng Testcontainers.

**Demo chạy cả ba ứng dụng**
- [Demo 02: gửi lại request nộp hồ sơ](../demo/02-idempotent-submit.md) đi qua các tình huống: gửi lại đúng request; dùng lại key cũ nhưng đổi số tiền vay; 5 request cùng key gửi đồng thời; request thiếu key hoặc sai key bị BFF từ chối.

**API nhận request từ client**
- [`SubmitApplicationIdempotencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationIdempotencyIT.java): gửi lại thì phát lại đúng kết quả cũ. Đổi một trường nghiệp vụ thì bị xung đột và dữ liệu cũ giữ nguyên. Hai khách hàng dùng chung key vẫn có hai hồ sơ riêng. Cùng key nhưng khác loại thao tác thì không xung đột.
- [`SubmitApplicationConcurrencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationConcurrencyIT.java): hai request cùng key đến đồng thời chỉ tạo một hồ sơ, bên thua nhận lại kết quả của bên thắng.
- [`SubmitApplicationRollbackIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationRollbackIT.java): ghi bản ghi idempotency lỗi thì không có hồ sơ nào được tạo.
- [`ConfirmDisbursementIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementIT.java) (`confirm_ShouldRejectWithoutChange_WhenSameKeyIsUsedWithAnotherAmount`): xác nhận giải ngân dùng lại key nhưng đổi số tiền thì bị từ chối, không thay đổi gì.
- [`SubmitLoanApplicationValidationWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/loanapplication/adapter/in/web/SubmitLoanApplicationValidationWebIT.java): BFF từ chối request thiếu key hoặc sai key mà không gọi sang Saga.

**Lời gọi sang hệ thống phí và Core**
- [`FeeCollectionGrpcServiceIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/fee/FeeCollectionGrpcServiceIT.java) (`collectFee_ShouldReturnSameResult_WhenSameFeeOperationIsCalledTwice`): thu phí hai lần cùng mã thao tác thì nhận cùng một kết quả.
- [`FeeRefundGrpcServiceIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/fee/FeeRefundGrpcServiceIT.java): nhiều lời gọi hoàn phí cùng mã chạy đồng thời chỉ lưu một kết quả. Một khoản phí không thể bị hoàn bởi một mã hoàn phí thứ hai.
- [`CoreDisbursementControllerIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/core/CoreDisbursementControllerIT.java) (`core_ShouldStoreAndReplayRejection_WhenNewTransferIsRejected`): Core lưu kết quả từ chối và trả lại đúng kết quả đó khi nhận lại cùng mã.
- [`DisbursementWorkerRecoveryIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerRecoveryIT.java) (`poll_ShouldRetryRefundWithSavedId_WhenAnotherWorkerTakesOver`): worker dừng giữa lúc hoàn phí. Worker khác tiếp quản và gửi lại đúng mã hoàn phí cũ, không tạo mã mới.

**Code chính**
- So khớp hash và quyết định phát lại hay xung đột: [`SubmitApplicationIdempotencyResolver`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationIdempotencyResolver.java)
- Tính hash của request: [`SubmitApplicationFingerprint`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationFingerprint.java)
- Một transaction cho bản ghi idempotency và hồ sơ: [`SubmitApplicationTransaction`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationTransaction.java)
- Bảng và ràng buộc: [`V2__create_submit_application_state.sql`](../../lending-saga-orchestrator/src/main/resources/db/migration/V2__create_submit_application_state.sql)

Phần tranh chấp khi nhiều request đến cùng lúc được trình bày kỹ hơn ở [Xử lý tranh chấp](concurrency-control.md).

## Giới hạn

- **Bản ghi idempotency chưa có hạn dùng.** Cột `expires_at` đã có trong bảng nhưng chưa được dùng. Bản ghi được giữ mãi và không có job dọn dẹp.
- **Chỉ hai thao tác có idempotency theo key**: nộp hồ sơ và xác nhận giải ngân. Ký hợp đồng nhận ra request gửi lại bằng cách so `contractVersion` với phiên bản đã ký, không dùng key.
- **Hành vi idempotency của hệ thống phí và Core là của bản giả lập.** Khi kết nối hệ thống thật, cần xác nhận hệ thống đó có chặn trùng theo mã thao tác như giả định hay không.
