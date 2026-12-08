# Saga bù trừ: hoàn phí khi Core Banking từ chối chuyển tiền

**Tóm tắt**

- **Vấn đề:** phí đã thu nhưng Core từ chối chuyển tiền. Khách mất phí mà không nhận được tiền vay.
- **Cách giải:** lưu từng bước trước khi đi tiếp, chỉ hoàn phí khi Core từ chối dứt khoát, dùng một mã hoàn phí cố định, và chỉ báo thất bại cho khách sau khi phí đã được hoàn.
- **Bằng chứng:** [Demo 07](../demo/07-core-rejection-fee-refund.md) đối chiếu hai database: lệnh chuyển tiền bị từ chối, phí được hoàn đúng một lần, hồ sơ chỉ thất bại sau khi hoàn phí.

## Vấn đề

Giải ngân một khoản vay gồm hai bước ở hai hệ thống khác nhau:

1. Thu phí giải ngân từ tài khoản khách hàng (dịch vụ phí, gọi qua gRPC).
2. Chuyển tiền vay vào tài khoản khách hàng (Core Banking, gọi qua REST).

Hai hệ thống này không chung database, nên không thể gói hai bước vào một transaction. Bước 1 thành công rồi bước 2 bị từ chối (ví dụ tài khoản nhận đã đóng) thì khách đã mất phí mà không nhận được tiền. Lúc đó phải **làm một thao tác ngược lại** cho bước đã xong: hoàn phí. Cách làm này gọi là Saga: chuỗi bước cục bộ, mỗi bước có một thao tác bù trừ (compensation) để dùng khi bước sau thất bại.

Phần khó không nằm ở việc gọi API hoàn phí, mà ở chỗ:

- tiến trình có thể dừng ở bất kỳ đâu (worker chết, mất mạng) mà không được quên việc hoàn phí;
- chỉ được hoàn khi chắc chắn tiền **chưa** chuyển;
- hoàn phí có thể phải thử lại nhiều lần nhưng chỉ được hoàn một lần;
- khách không được thấy "giải ngân thất bại" khi phí còn chưa được trả lại.

## Cách giải

Saga orchestrator điều phối theo kiểu **orchestration**: một service duy nhất quyết định bước tiếp theo dựa trên trạng thái đã lưu của giao dịch giải ngân. Mỗi giao dịch là một dòng trong bảng `disbursement_transaction`, và cột `execution_status` chính là nhật ký của Saga.

```mermaid
stateDiagram-v2
    [*] --> INIT
    INIT --> FEE_COLLECTED: thu phí thành công
    INIT --> FAILED: dịch vụ phí từ chối (chưa có gì để bù)
    FEE_COLLECTED --> CORE_DISBURSING: lưu coreTraceNo rồi mới gửi lệnh
    CORE_DISBURSING --> COMPLETED: Core báo đã chuyển
    CORE_DISBURSING --> CORE_TIMEOUT_UNKNOWN: chưa rõ kết quả
    CORE_TIMEOUT_UNKNOWN --> COMPLETED: hỏi lại, Core báo đã chuyển
    CORE_TIMEOUT_UNKNOWN --> FEE_REFUNDING: hỏi lại, Core báo từ chối
    CORE_DISBURSING --> FEE_REFUNDING: Core từ chối dứt khoát
    FEE_REFUNDING --> FAILED: dịch vụ phí xác nhận đã hoàn
    COMPLETED --> [*]
    FAILED --> [*]
```

Các điểm chính:

**1. Mỗi bước được lưu trước khi đi tiếp.** Worker nhận một giao dịch, đọc trạng thái và làm đúng một bước: `INIT` thì thu phí, `FEE_COLLECTED` thì gửi lệnh chuyển tiền, `CORE_DISBURSING` hoặc `CORE_TIMEOUT_UNKNOWN` thì hỏi trạng thái, `FEE_REFUNDING` thì hoàn phí. Kết quả được ghi xuống database rồi bước sau mới chạy. Worker chết ở đâu thì worker khác tiếp tục từ đúng trạng thái đó.

**2. Chỉ bù trừ cho bước đã có hiệu lực, và chỉ khi thất bại là chắc chắn.**

| Tình huống | Xử lý |
|---|---|
| Dịch vụ phí từ chối thu phí | Chưa có gì để bù. Giao dịch `FAILED` với lý do `FEE_COLLECTION_DEFINITIVE_FAILURE`. |
| Core từ chối dứt khoát | Phí đã thu nên phải hoàn. Giao dịch chuyển sang `FEE_REFUNDING`. |
| Không rõ Core đã chuyển tiền chưa (timeout, mất kết nối) | **Không** hoàn phí. Giao dịch chờ ở `CORE_TIMEOUT_UNKNOWN` và hỏi lại Core trạng thái của chính lệnh cũ. Tiền có thể đã chuyển, hoàn phí lúc này là sai (xem [Không đoán khi không biết](unknown-outcome.md)). |

**3. Mã hoàn phí được tạo cùng lúc với quyết định hoàn phí.** Lệnh `UPDATE` ghi nhận Core từ chối cũng ghi luôn `refund_operation_id` và trạng thái `FEE_REFUNDING`. Mọi lần thử hoàn phí sau đó, kể cả do worker khác làm, đều dùng lại đúng mã này. Dịch vụ phí chặn trùng theo mã, nên khoản phí chỉ được hoàn một lần (chi tiết ở [Idempotency](idempotency.md)).

**4. Chỉ xác nhận khi có bằng chứng, và thử lại có giới hạn.** Chỉ phản hồi `REFUNDED` kèm mã tham chiếu hợp lệ mới được coi là đã hoàn. Timeout, dịch vụ không phản hồi, mã lỗi lạ hay phản hồi sai định dạng đều được coi là chưa rõ: không lưu gì, giao dịch giữ nguyên `FEE_REFUNDING` và được thử lại với cùng mã.

Việc thử lại có hạn (`operator-review-after`, tính từ lúc tạo giao dịch). Quá hạn mà hoàn phí vẫn chưa được xác nhận thì giao dịch được gắn cờ `FEE_REFUND_UNCONFIRMED` và chờ người vận hành. Nếu dịch vụ phí từ chối chính request (mã gRPC `INVALID_ARGUMENT`, ví dụ cùng mã hoàn phí nhưng nội dung khác), thử lại cũng vô ích, nên giao dịch được gắn cờ `FEE_REFUND_REQUEST_REJECTED` ngay. Khi có cờ, giao dịch vẫn ở `FEE_REFUNDING` và hồ sơ vẫn ở `DISBURSING`: chưa có xác nhận thì không ghi thất bại. Cơ chế cờ được trình bày ở [Không đoán khi không biết](unknown-outcome.md).

**5. Khách chỉ thấy thất bại sau khi phí đã được trả.** Trong lúc chờ hoàn phí, hồ sơ vay vẫn ở `DISBURSING`. Khi dịch vụ phí xác nhận, Saga ghi giao dịch `FAILED` (lý do `CORE_REJECTED_FEE_REFUNDED`) và hồ sơ `DISBURSEMENT_FAILED` **trong cùng một transaction**. Nếu cập nhật hồ sơ lỗi, cả hai rollback và giao dịch vẫn ở `FEE_REFUNDING`.

**6. Database chặn trạng thái thiếu bằng chứng.** Ràng buộc `CHECK` trong migration bắt buộc:
- `FEE_REFUNDING` phải có mã phí đã thu, `coreTraceNo`, mã từ chối của Core và `refund_operation_id`;
- `FAILED` với lý do `CORE_REJECTED_FEE_REFUNDED` phải có thêm `fee_refund_ref` (mã tham chiếu của khoản hoàn).

Vì vậy, kể cả code có lỗi, database không thể chứa một giao dịch "thất bại do Core từ chối" mà không có bằng chứng phí đã được hoàn.

**7. Lời gọi ra ngoài nằm ngoài transaction.** Mỗi lần ghi kết quả là một transaction ngắn có điều kiện, xem [Xử lý tranh chấp](concurrency-control.md).

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Distributed transaction (2PC, XA) giữa Saga, dịch vụ phí và Core | Hệ thống ngân hàng bên ngoài thường không hỗ trợ. Nếu có, mọi bên phải giữ khóa trong suốt lời gọi chậm nhất. |
| Gọi hoàn phí ngay trong khối `catch` khi Core từ chối | Quyết định chỉ nằm trong bộ nhớ. Worker chết ngay sau đó thì không ai biết còn khoản phí phải hoàn. |
| Ghi `FAILED` trước rồi mới hoàn phí | Khách thấy thất bại trong khi phí chưa được trả. Nếu hoàn phí không bao giờ thành công, hệ thống không còn trạng thái nào nhắc phải làm tiếp. |
| Hoàn phí cho mọi lỗi từ Core, kể cả timeout | Timeout không có nghĩa là thất bại. Tiền có thể đã chuyển, khách vừa nhận tiền vừa được hoàn phí. |
| Choreography: mỗi service phát sự kiện, service khác tự phản ứng | Cần message broker. Luồng giải ngân bị rải ra nhiều nơi, khó biết một giao dịch đang ở đâu. Với orchestration, toàn bộ trạng thái nằm trong một dòng. |

## Bằng chứng

Các integration test chạy trên PostgreSQL thật bằng Testcontainers.

**Demo chạy cả ba ứng dụng**
- [Demo 07: Core từ chối và hoàn phí](../demo/07-core-rejection-fee-refund.md): Core từ chối vì tài khoản đã đóng. Demo đối chiếu giữa hai database rằng lệnh chuyển tiền bị từ chối, khoản phí được hoàn đúng một lần với đúng mã, và hồ sơ chỉ chuyển sang `DISBURSEMENT_FAILED` sau khi phí đã hoàn.
- [Demo 05: giải ngân](../demo/05-disbursement.md) (Thời điểm 6): dịch vụ phí từ chối thu phí, giao dịch thất bại ngay mà không cần bù trừ.

**Luồng bù trừ**
- [`DisbursementExecutionIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementExecutionIT.java) (`execute_ShouldFailOnlyAfterRefund_WhenCoreRejects`): Core từ chối thì giao dịch qua `FEE_REFUNDING` trước, hồ sơ chỉ thất bại sau khi hoàn phí.
- [`DisbursementOrchestrationServiceTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementOrchestrationServiceTest.java): hoàn phí dùng mã đã lưu rồi mới ghi kết quả; hoàn phí chưa rõ thì không lưu gì; hỏi trạng thái thấy bị từ chối thì chuyển sang hoàn phí mà không gửi lại lệnh chuyển tiền; quá hạn mà vẫn chưa xác nhận thì gắn cờ chờ người vận hành (`execute_ShouldWaitForOperator_WhenRefundStaysUnconfirmedPastDeadline`); dịch vụ phí từ chối request thì gắn cờ ngay (`execute_ShouldWaitForOperatorAtOnce_WhenFeeServiceRefusesRefundRequest`).
- [`DisbursementFeeRefundPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementFeeRefundPersistenceIT.java): ghi nhận Core từ chối giữ hồ sơ ở `DISBURSING`; giao dịch và hồ sơ thất bại cùng nhau; phiên bản hồ sơ thay đổi thì giao dịch cũng rollback; worker không còn giữ lease thì không đổi gì.
- [`DisbursementWorkerRecoveryIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerRecoveryIT.java) (`poll_ShouldRetryRefundWithSavedId_WhenAnotherWorkerTakesOver`): worker dừng giữa lúc hoàn phí, worker khác tiếp quản và hoàn với đúng mã cũ.
- [`SimulatorFeeRefundAdapterTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/SimulatorFeeRefundAdapterTest.java): chỉ xác nhận hợp lệ mới được coi là đã hoàn. Timeout, lỗi tạm thời, mã lỗi lạ và phản hồi sai đều trả về "thử lại". Riêng `INVALID_ARGUMENT` trả về "request bị từ chối".

**Ràng buộc database**
- [`DisbursementTransactionMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementTransactionMigrationIT.java) (`update_ShouldRejectMissingField_WhenCoreRejected`): xóa bất kỳ trường bằng chứng nào của giao dịch đang hoàn phí hoặc đã hoàn phí đều bị database từ chối.

**Phía dịch vụ phí giả lập**
- [`FeeRefundGrpcServiceIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/fee/FeeRefundGrpcServiceIT.java): nhiều lời gọi hoàn phí cùng mã chỉ lưu một kết quả; một khoản phí không thể bị hoàn bởi mã thứ hai.

**Code chính**
- Chọn bước theo trạng thái và gọi hệ thống ngoài: [`DisbursementOrchestrationService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementOrchestrationService.java)
- Các transaction ngắn ghi kết quả, gồm việc cho giao dịch và hồ sơ thất bại cùng nhau: [`DisbursementExecutionTransaction`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementExecutionTransaction.java)
- Diễn giải phản hồi hoàn phí: [`SimulatorFeeRefundAdapter`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/SimulatorFeeRefundAdapter.java)
- Ràng buộc của trạng thái hoàn phí: [`V11__add_disbursement_fee_refund.sql`](../../lending-saga-orchestrator/src/main/resources/db/migration/V11__add_disbursement_fee_refund.sql)

## Giới hạn

- **Chưa có công cụ cho người vận hành.** Giao dịch bị gắn cờ được ghi log ERROR, nhưng người vận hành phải tra và sửa trực tiếp trong database. Chưa có API, màn hình hay cảnh báo chủ động (metric, alert).
- **Thử lại không giãn cách.** Trước hạn, hoàn phí được thử lại mỗi khi lease hết hạn, chưa có giãn cách tăng dần.
- **Chỉ có một thao tác bù trừ.** Saga có hai bước tiến (thu phí, chuyển tiền) và một bước bù (hoàn phí). Code viết riêng cho luồng giải ngân, không phải một framework Saga dùng chung.
- **Hành vi của dịch vụ phí và Core là của bản giả lập.** Khi kết nối hệ thống thật, cần xác nhận hệ thống đó trả kết quả từ chối dứt khoát và chặn trùng mã hoàn phí như giả định.
