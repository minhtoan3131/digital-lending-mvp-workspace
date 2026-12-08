# Không đoán khi không biết: xử lý kết quả chưa rõ từ Core Banking

**Tóm tắt**

- **Vấn đề:** Core Banking không trả lời kịp. Tiền có thể đã chuyển hoặc chưa, và đoán sai theo hướng nào cũng gây thiệt hại.
- **Cách giải:** lưu mã lệnh trước khi gửi. Chưa rõ kết quả thì chỉ hỏi trạng thái theo mã cũ, không bao giờ gửi lại. Quá hạn mà vẫn chưa rõ thì dừng và chờ người vận hành.
- **Bằng chứng:** [Demo 06](../demo/06-core-unknown-outcome-recovery.md): Core chuyển tiền nhưng trả lời sau khi Saga hết thời gian chờ. Saga hoàn tất nhờ hỏi trạng thái, và nhật ký Simulator ghi đúng một lệnh chuyển tiền.

## Vấn đề

Khi gọi một hệ thống khác qua mạng, câu trả lời không chỉ có "thành công" hoặc "thất bại". Còn một trường hợp thứ ba: **không biết**. Saga gửi lệnh chuyển tiền sang Core Banking rồi hết thời gian chờ. Có thể lệnh chưa tới nơi. Cũng có thể Core đã chuyển tiền xong, chỉ là câu trả lời đến chậm hoặc bị mất trên đường về.

Với lệnh chuyển tiền, đoán sai theo hướng nào cũng gây thiệt hại:

| Đoán | Nếu thực tế ngược lại |
|---|---|
| Timeout là thất bại, báo khách giải ngân không thành công | Khách đã nhận tiền nhưng hồ sơ ghi thất bại. Nếu còn hoàn phí thì khách vừa nhận tiền vừa được hoàn phí. |
| Gửi lại lệnh cho chắc | Lệnh đầu đã thành công, khách nhận tiền hai lần. |
| Gửi lại với mã tham chiếu mới | Core không nhận ra lệnh cũ, chuyển tiền lần hai. |

## Cách giải

Nguyên tắc: **chỉ kết luận khi có câu trả lời rõ ràng. Còn lại là "chưa rõ", và với "chưa rõ" thì hỏi lại chứ không làm lại.**

**1. Ba loại kết quả, kiểu dữ liệu buộc phải xử lý cả ba.** Adapter gọi Core trả về `CoreDisbursementResult`, một sealed interface (kiểu đóng, chỉ có đúng các lớp con khai báo sẵn) gồm `Booked`, `Rejected` và `Unknown`. Service dùng `switch` trên kiểu này, nên compiler báo lỗi nếu quên xử lý trường hợp `Unknown`.

**2. Tiêu chí để coi là "rõ" rất hẹp.**

| Phản hồi của Core | Saga hiểu là |
|---|---|
| HTTP 2xx, đúng mã lệnh đã gửi, `transactionStatus = BOOKED`, có mã giao dịch hợp lệ | `Booked`: tiền đã chuyển |
| HTTP 2xx, đúng mã lệnh đã gửi, `transactionStatus = REJECTED`, có mã từ chối hợp lệ | `Rejected`: từ chối dứt khoát, chuyển sang hoàn phí |
| Timeout, mất kết nối | `Unknown` |
| HTTP 4xx, 5xx | `Unknown`. Lỗi HTTP không chứng minh lệnh chưa được thực hiện. |
| HTTP 2xx nhưng sai mã lệnh, thiếu trường, trạng thái lạ | `Unknown` |
| Hỏi trạng thái được 404 | `Unknown`. Core chưa thấy lệnh không có nghĩa là lệnh sẽ không bao giờ tới. |

Mọi exception phát sinh sau khi lệnh có thể đã rời Saga đều được chuyển thành `Unknown`, không để lọt ra ngoài thành một lỗi chung chung.

**3. Lưu mã lệnh trước khi gửi.** Saga sinh `coreTraceNo`, ghi nó cùng trạng thái `CORE_DISBURSING` và commit, rồi mới gửi lệnh. Worker chết giữa chừng thì database vẫn còn mã của lệnh có thể đã gửi. Token gọi Core được lấy **trước** bước ghi này, nên lỗi lấy token không để lại dấu vết "đã gửi" trong khi thực tế chưa gửi gì.

**4. "Chưa rõ" thì hỏi trạng thái, không gửi lại.** Khi kết quả là `Unknown`, giao dịch chuyển sang `CORE_TIMEOUT_UNKNOWN` kèm thời điểm hỏi lại `next_attempt_at` (5 giây trong cấu hình chạy local). Lần sau worker chỉ gọi `GET` trạng thái theo đúng `coreTraceNo` cũ. Giao dịch đang ở `CORE_DISBURSING` khi được nhận lại (worker trước chết lúc đang gửi) cũng chỉ được hỏi trạng thái. Không có đường nào trong code gửi lại lệnh chuyển tiền cho một giao dịch đã có `coreTraceNo`.

**5. Khách hàng thấy đúng sự thật.** Trong lúc chưa rõ, hồ sơ vẫn ở `DISBURSING`. Hồ sơ chỉ sang `DISBURSED` khi Core xác nhận, hoặc đi vào luồng hoàn phí khi Core từ chối dứt khoát (xem [Saga bù trừ](saga-compensation.md)).

**6. Có hạn cho việc tự xử lý, quá hạn thì chuyển cho người.** Hỏi lại mãi cũng không phải cách: nếu lệnh thật sự chưa tới Core, câu trả lời sẽ luôn là "chưa rõ". Mỗi giao dịch có một hạn tự xử lý (`operator-review-after`, 30 phút trong cấu hình chạy local, tính từ lúc tạo giao dịch). Saga vẫn hỏi Core ở mỗi vòng. Chỉ khi kết quả vẫn là "chưa rõ" **và** đã quá hạn, Saga mới gắn cờ `operator_review_reason = CORE_OUTCOME_UNRESOLVED`, ghi log ERROR kèm các mã cần tra cứu, và worker không nhận giao dịch đó nữa. Một lệnh vừa gửi đi luôn được hỏi trạng thái ít nhất một lần trước khi có thể bị dừng. Lúc khởi động, ứng dụng kiểm tra hạn này dài hơn lease và chu kỳ hỏi lại, để giao dịch luôn còn ít nhất một lần thử tự động.

Khi gắn cờ, hệ thống vẫn không đoán:
- trạng thái giao dịch giữ nguyên `CORE_TIMEOUT_UNKNOWN`, vì đó vẫn là sự thật;
- hồ sơ vẫn ở `DISBURSING`, không bị ghi thất bại;
- không gửi lại lệnh, không hoàn phí.

Người vận hành đối soát với Core rồi mới kết luận. Xóa cờ thì worker tự chạy tiếp từ đúng trạng thái cũ.

**7. Phía Core vẫn chặn trùng.** Nếu lệnh cũ tới Core muộn, Core chặn trùng theo `client_transaction_ref` nên không có giao dịch thứ hai (xem [Idempotency](idempotency.md)).

**Áp dụng tương tự với dịch vụ phí.** Chỉ phản hồi `DECLINED` rõ ràng mới khiến giao dịch thất bại. Timeout hay dịch vụ không phản hồi thì không lưu gì và thu lại sau, với cùng `fee_operation_id`. Với hoàn phí cũng vậy: chỉ `REFUNDED` có mã tham chiếu mới được coi là đã hoàn. Hoàn phí quá hạn mà chưa được xác nhận cũng được gắn cờ chờ người vận hành theo cùng cơ chế.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Retry tự động của HTTP client (Spring Retry, Resilience4j) cho lệnh chuyển tiền | Retry không biết lệnh trước đã có hiệu lực hay chưa. An toàn cho lệnh đọc, nguy hiểm cho lệnh chuyển tiền. |
| Coi mọi lỗi 4xx là từ chối | 4xx có thể đến từ gateway, lỗi xác thực hoặc cấu hình, không phải câu trả lời nghiệp vụ của Core về lệnh này. |
| Coi 404 khi hỏi trạng thái là "chưa gửi", rồi gửi lại | Lệnh có thể đang trên đường tới hoặc Core chưa ghi xong. Gửi lại lúc đó có thể chuyển tiền hai lần. |
| Ném exception và để tầng trên tự xử lý | Exception chung chung xóa mất khác biệt giữa "thất bại" và "không biết". Tầng trên dễ coi tất cả là thất bại. |
| Sinh mã lệnh lúc gửi, không lưu trước | Worker chết sau khi gửi thì không còn mã để hỏi trạng thái. |
| Hỏi quá N lần thì kết luận thất bại | Lại là đoán: hết số lần hỏi không làm "chưa rõ" thành "thất bại". Hệ thống chỉ được dừng tự động và chuyển quyết định cho người. |
| Hỏi lại mãi không giới hạn | Giao dịch treo im lặng, không ai biết phải xử lý. Cờ và log ERROR làm cho giao dịch treo hiện ra để người xử lý. |

## Bằng chứng

Các integration test chạy trên PostgreSQL thật bằng Testcontainers.

**Demo chạy cả ba ứng dụng**
- [Demo 06: Core Banking trả lời quá chậm](../demo/06-core-unknown-outcome-recovery.md): Core chuyển tiền ngay nhưng 5 giây sau mới trả lời, trong khi Saga chỉ chờ 2 giây. Demo chụp lại lúc hai database lệch nhau (Saga ghi chưa rõ, Core đã chuyển). Sau đó Saga hỏi lại và hoàn tất. Nhật ký Simulator cho thấy lệnh chuyển tiền chỉ được gửi một lần.
- [Demo 05: giải ngân](../demo/05-disbursement.md) (Thời điểm 7 và 8): dịch vụ phí không phản hồi, Saga không ghi thất bại mà thu lại khi dịch vụ hoạt động trở lại.

**Phân loại phản hồi**
- [`SimulatorCoreDisbursementAdapterTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/SimulatorCoreDisbursementAdapterTest.java): chỉ phản hồi hợp lệ cho đúng lệnh mới là `Booked` hoặc `Rejected`. Lỗi HTTP, timeout, mất kết nối, lỗi không lường trước và phản hồi thiếu thông tin đều là `Unknown`, ở cả lệnh chuyển tiền lẫn lệnh hỏi trạng thái.

**Không gửi lại lệnh**
- [`DisbursementWorkerRecoveryIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerRecoveryIT.java):
  - `poll_ShouldNotSendAgain_WhenCoreResultIsUnknown`, `poll_ShouldNotSendAgain_WhenWorkerFailsDuringSend`: kết quả chưa rõ hoặc worker lỗi khi gửi thì không gửi lại.
  - `poll_ShouldNeverSend_WhenMarkedTicketWasAbandonedBeforeSend`: đã lưu mã nhưng worker chết trước khi gửi, lần sau cũng chỉ hỏi trạng thái.
  - `poll_ShouldCompleteByStatusCheck_WhenCoreBooksButAnswerIsLost`: Core đã chuyển nhưng mất câu trả lời, Saga hoàn tất nhờ hỏi trạng thái.
  - `poll_ShouldOnlyAskForStatus_WhenCoreStaysUnknownForManyRounds`: chưa rõ qua nhiều vòng thì vẫn chỉ hỏi, không bao giờ gửi.
  - `poll_ShouldSendOnLaterClaim_WhenTokenWasUnavailable`: lỗi lấy token thì chưa gửi gì, lần sau gửi bình thường.
  - `poll_ShouldWaitForOperator_WhenCoreStaysUnknownPastDeadline`: Core vẫn chưa rõ khi đồng hồ vượt hạn thì giao dịch được gắn cờ, giữ `CORE_TIMEOUT_UNKNOWN`, hồ sơ vẫn `DISBURSING`. Một ngày sau, worker khác cũng không hỏi Core, không gửi lệnh và không hoàn phí cho giao dịch này.
- [`DisbursementExecutionIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementExecutionIT.java): `execute_ShouldCommitMarkBeforeCoreCall_WhenCoreStepRuns` (mã lệnh được commit trước khi gọi Core), `execute_ShouldSaveUnknownAndKeepApplication_WhenCoreResultIsUnknown` (hồ sơ giữ `DISBURSING`), `execute_ShouldScheduleNewCheck_WhenUnknownTransferIsNotFound` (404 thì hẹn hỏi lại).
- [`DisbursementOrchestrationServiceTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementOrchestrationServiceTest.java): `execute_ShouldWaitForOperator_WhenCoreStaysUnknownPastDeadline` (quá hạn mà vẫn chưa rõ thì gắn cờ), `execute_ShouldScheduleCheck_WhenDispatchedTransferIsUnknownPastDeadline` (lệnh vừa gửi vẫn được hỏi lại một lần), `execute_ShouldSaveBookedResult_WhenStatusCheckFindsTransferPastDeadline` (Core xác nhận sau hạn thì vẫn ghi hoàn tất).

**Cờ chờ người vận hành**
- [`DisbursementOperatorReviewIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementOperatorReviewIT.java): gắn cờ không làm đổi trạng thái và các mã đã lưu; worker không bao giờ nhận giao dịch có cờ; xóa cờ thì worker nhận lại và chạy tiếp từ đúng bước cũ.
- [`DisbursementTransactionMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementTransactionMigrationIT.java): database chỉ cho gắn cờ khi giao dịch đang chưa rõ kết quả hoặc đang hoàn phí, và giao dịch có cờ không được giữ lease.

**Code chính**
- Phân loại phản hồi của Core: [`SimulatorCoreDisbursementAdapter`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/SimulatorCoreDisbursementAdapter.java)
- Ba loại kết quả: [`CoreDisbursementResult`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/port/out/CoreDisbursementResult.java)
- Lưu mã trước khi gửi, hỏi trạng thái thay vì gửi lại, gắn cờ khi quá hạn: [`DisbursementOrchestrationService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementOrchestrationService.java)
- Hạn tự xử lý: [`OperatorReviewDeadline`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/domain/OperatorReviewDeadline.java)
- Cột cờ và ràng buộc: [`V12__add_disbursement_operator_review.sql`](../../lending-saga-orchestrator/src/main/resources/db/migration/V12__add_disbursement_operator_review.sql)

## Giới hạn

- **Chưa có công cụ cho người vận hành.** Giao dịch quá hạn được gắn cờ và ghi log ERROR, nhưng chưa có API hay màn hình để người vận hành ghi kết luận sau khi đối soát. Hiện phải tra và sửa trực tiếp trong database. Cũng chưa có cảnh báo chủ động (metric, alert), chỉ có log.
- **Hạn tính từ lúc tạo giao dịch**, không tính riêng cho từng bước. Bước thu phí kéo dài thì thời gian còn lại cho việc hỏi Core ngắn đi.
- **Chu kỳ hỏi lại cố định**, chưa giãn cách tăng dần.
- **Hành vi của Core là của bản giả lập.** Core thật cần có API tra trạng thái theo mã tham chiếu của bên gửi và chặn trùng theo mã đó. Nếu không có, cách làm này phải đổi sang đối soát theo file hoặc theo báo cáo cuối ngày.
