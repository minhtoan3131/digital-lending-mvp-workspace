# Dữ liệu tự bảo vệ: database chặn trạng thái sai, kể cả khi code có lỗi

**Tóm tắt**

- **Vấn đề:** một nhánh code lỗi, một câu SQL chạy tay hay một migration mới có thể ghi ra dòng ở trạng thái không thể có. Lỗi kiểu này thường chỉ lộ ra khi đối soát.
- **Cách giải:** mỗi luật được giữ ở ba lớp: constructor của đối tượng domain, câu `UPDATE` có điều kiện, và hơn 60 ràng buộc `CHECK` trong PostgreSQL, phần lớn ở dạng "có khi và chỉ khi".
- **Bằng chứng:** integration test chèn thẳng dữ liệu sai bằng SQL, bỏ qua code Java, để chứng minh chính database chặn được.

## Vấn đề

Luồng giải ngân có nhiều luật nghiệp vụ về hình dạng của dữ liệu:

- giao dịch `COMPLETED` phải có mã tham chiếu của Core, để còn đối soát;
- đã thu phí thì phải có mã giao dịch phí, để còn hoàn phí khi cần;
- đang hoàn phí thì phải có mã hoàn phí và mã từ chối của Core;
- giao dịch đã kết thúc thì không worker nào được giữ nó;
- hồ sơ chỉ có số tiền được duyệt khi đã qua bước duyệt;
- hợp đồng đã ký thì phải có phiên bản và thời điểm ký.

Nếu những luật này chỉ nằm trong code Java, chúng bị bỏ qua mỗi khi dữ liệu được ghi theo đường khác: một nhánh code có lỗi, một câu query mới viết thiếu điều kiện, một câu SQL người vận hành chạy tay, hay một migration sau này. Kết quả là một dòng ở trạng thái không thể có, ví dụ giao dịch `COMPLETED` mà không có mã Core, hoặc giao dịch `FAILED` mà không rõ lý do.

Với hệ thống chuyển tiền, một dòng sai như vậy còn tệ hơn một lỗi báo ngay. Nó nằm im trong database, và chỉ bị phát hiện khi đối soát, có khi nhiều tuần sau.

## Cách giải

Nguyên tắc chung: **mỗi luật được giữ ở nhiều lớp, và lớp cuối cùng là database.** Mỗi lớp bắt một loại sai khác nhau.

**1. Đối tượng domain không cho tạo trạng thái sai.** Constructor của [`DisbursementTransaction`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/domain/DisbursementTransaction.java) kiểm tra cùng các luật mà database kiểm tra: lease phải có đủ người giữ và thời hạn, giao dịch đã kết thúc không được giữ lease, mã Core chỉ có khi `COMPLETED`, cờ chờ người vận hành phải khớp trạng thái. Code không thể tạo ra một đối tượng sai, nên lỗi lộ ra ngay ở unit test, trước khi có gì được ghi xuống.

**2. Câu `UPDATE` có điều kiện giữ đúng thứ tự chuyển trạng thái.** Mỗi bước chuyển là một câu `UPDATE` kèm điều kiện về trạng thái hiện tại và `version`. Ví dụ, hồ sơ chỉ chuyển sang `DISBURSING` khi đang `APPROVED` và hợp đồng đã ký:

```sql
UPDATE LoanApplicationEntity application
SET application.applicationStatus = :disbursingStatus, ...
WHERE application.id = :applicationId
  AND application.applicationStatus = :approvedStatus
  AND application.contractSigned = true
  AND application.version = :expectedVersion
```

Điều kiện không khớp thì câu lệnh đổi 0 dòng, và code biết ngay là không được phép đi tiếp. Không có cách nào "nhảy cóc" từ `PENDING_EVALUATION` sang `DISBURSING` qua các câu lệnh này. Với giao dịch giải ngân, câu `UPDATE` còn kiểm tra worker đang giữ lease, như đã trình bày ở [Xử lý tranh chấp](concurrency-control.md).

**3. Ràng buộc `CHECK` giữ hình dạng đúng của từng dòng.** Saga có hơn 60 ràng buộc `CHECK`, 7 ràng buộc `UNIQUE` và 3 khóa ngoại. Chúng chia thành các nhóm:

| Nhóm | Ví dụ |
|---|---|
| Danh sách giá trị đóng | `execution_status`, `failure_reason`, loại sự kiện audit. Kỳ hạn vay chỉ được là 6, 12, 18, 24 hoặc 36 tháng; tiền tệ chỉ là `VND`. |
| "Có khi và chỉ khi" | `(execution_status = 'COMPLETED') = (core_reference_no IS NOT NULL)` |
| Các trường đi theo nhóm | `lease_owner` và `lease_until` cùng có hoặc cùng không. Ba trường của hợp đồng (đã ký, phiên bản, thời điểm ký) đi cùng nhau. |
| Gắn với trạng thái | Số tiền được duyệt chỉ có từ `APPROVED` trở đi. Mỗi lý do chờ người vận hành chỉ hợp lệ ở đúng một trạng thái. Giao dịch đã kết thúc không giữ lease. |
| Giá trị an toàn | Mã lỗi phải khớp `^[A-Z][A-Z0-9_]{0,63}$`, nên message gốc của exception hay dữ liệu cá nhân không thể lọt vào cột này. Cột JSONB phải là một object. |
| `UNIQUE` là chốt cuối | Một giao dịch giải ngân cho mỗi hồ sơ. Mã thu phí, mã chuyển tiền và mã hoàn phí không bao giờ dùng lại. Idempotency key là duy nhất theo khách hàng và loại thao tác. |

Nhóm "có khi và chỉ khi" là nhóm quan trọng nhất. Viết điều kiện dạng **so sánh bằng** giữa hai vế logic sẽ chặn được cả hai hướng sai. Giao dịch `COMPLETED` phải có mã Core, và giao dịch chưa `COMPLETED` thì **không được** có mã Core. Một mã Core xuất hiện sớm là dấu hiệu code ghi sai. Luật một chiều kiểu "`COMPLETED` thì phải có mã" sẽ để lọt dấu hiệu đó. Migration V4 đã thay đúng một luật một chiều như vậy bằng luật hai chiều.

Đây là phần ràng buộc được thêm khi có luồng hoàn phí ([V11](../../lending-saga-orchestrator/src/main/resources/db/migration/V11__add_disbursement_fee_refund.sql)):

```sql
-- Đang hoàn phí, hoặc đã thất bại sau khi hoàn phí, khi và chỉ khi có mã hoàn phí
CHECK (
    (execution_status = 'FEE_REFUNDING'
        OR failure_reason IS NOT DISTINCT FROM 'CORE_REJECTED_FEE_REFUNDED')
    = (refund_operation_id IS NOT NULL)
)
```

**4. Cẩn thận với NULL trong `CHECK`.** PostgreSQL coi một ràng buộc `CHECK` là đạt khi biểu thức trả về `TRUE` **hoặc `NULL`**. Nếu viết `failure_reason = 'CORE_REJECTED_FEE_REFUNDED'`, thì với dòng chưa có lý do thất bại, biểu thức trả về `NULL` và ràng buộc **không chặn gì cả**. Vì vậy các ràng buộc liên quan tới cột có thể NULL dùng `IS NOT DISTINCT FROM` và `IS DISTINCT FROM`, để NULL được coi là "không bằng" thay vì "không biết".

**5. Java và database dùng chung một bộ luật.**

- Adapter đọc **tên** ràng buộc khi gặp lỗi vi phạm. Vi phạm `uk_disbursement_transaction_application` nghĩa là một request khác vừa tạo giao dịch cho cùng hồ sơ, một tình huống tranh chấp bình thường, nên được dịch thành lỗi nghiệp vụ. Mọi vi phạm khác giữ nguyên lỗi gốc, để lỗi trong code không bị che đi.
- Hibernate chạy ở chế độ `ddl-auto: validate`: nếu mapping của entity không khớp schema do Flyway tạo, ứng dụng không khởi động.
- Một test chèn thử mọi giá trị của enum `DisbursementExecutionStatus` vào database. Thêm trạng thái mới ở Java mà quên sửa `CHECK` thì test này hỏng.

**6. Migration không làm hỏng dữ liệu cũ.**

- [V5](../../lending-saga-orchestrator/src/main/resources/db/migration/V5__harden_contract_signing_invariants.sql) siết luật phiên bản hợp đồng. Trước khi thay ràng buộc, migration kiểm tra dữ liệu hiện có và dừng hẳn (`RAISE EXCEPTION`) nếu có dòng không đạt luật mới. Không có chuyện ràng buộc mới được áp lên dữ liệu cũ đang sai.
- [V10](../../lending-saga-orchestrator/src/main/resources/db/migration/V10__add_disbursement_next_attempt.sql) điền `next_attempt_at` cho các giao dịch đang chờ hỏi Core **trước** khi thêm ràng buộc bắt buộc cột này. Giá trị điền vào là một thời điểm trong quá khứ, nên các giao dịch đó được hỏi lại ngay.

**7. Mỗi dữ kiện chỉ lưu ở một chỗ.** Bảng `disbursement_transaction` không có cột số tiền. Số tiền giải ngân chỉ nằm ở `loan_application.approved_amount`. Không có hai nguồn số tiền nào có thể lệch nhau.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Chỉ kiểm tra trong code Java | Mọi đường ghi khác đều bỏ qua luật: câu SQL chạy tay, query mới viết thiếu điều kiện, migration sau này. |
| Chỉ dựa vào ràng buộc database | Lỗi chỉ lộ ra lúc ghi, với thông báo khó hiểu. Code nghiệp vụ không biết luật nên dễ tạo đối tượng sai từ đầu. |
| Luật một chiều: "`COMPLETED` thì phải có mã Core" | Không chặn được trường xuất hiện sai thời điểm, ví dụ dòng `INIT` mà đã có mã Core. |
| Viết điều kiện bằng `=` với cột có thể NULL | Biểu thức trả về NULL và `CHECK` coi là đạt. Ràng buộc trông đúng nhưng không chặn gì. |
| Trigger kiểm tra cả bước chuyển trạng thái | Logic bị giấu trong database, khó đọc và khó test. `CHECK` cho hình dạng của dòng, cộng với `UPDATE` có điều kiện cho bước chuyển, đủ cho nhu cầu hiện tại. |
| Thêm trạng thái mới cho giao dịch chờ người vận hành | Phải sửa mọi ràng buộc đang liệt kê trạng thái, và mất thông tin giao dịch dừng ở bước nào. Thay vào đó, dự án dùng một cờ riêng với ràng buộc gắn cờ vào đúng trạng thái. |

## Bằng chứng

Các integration test chạy trên PostgreSQL thật bằng Testcontainers. Phần lớn test ràng buộc chèn thẳng dữ liệu bằng SQL, bỏ qua code Java, để chứng minh chính database chặn được dòng sai.

**Ràng buộc của database**
- [`DisbursementTransactionMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementTransactionMigrationIT.java): hơn 30 trường hợp giao dịch giải ngân sai bị từ chối. Ví dụ: chỉ có `lease_owner` mà thiếu `lease_until`, giao dịch đã kết thúc vẫn giữ lease, đã thu phí mà thiếu mã giao dịch phí, có mã Core trước khi bắt đầu chuyển tiền, mã hoàn phí dùng cho hai giao dịch, cờ chờ người vận hành không khớp trạng thái. `insert_ShouldAcceptStatus_WhenStatusIsInJavaEnum` kiểm tra mọi giá trị enum Java đều được database chấp nhận.
- [`UnderwritingExecutionPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/UnderwritingExecutionPersistenceIT.java): từ chối `version` âm, thời điểm cập nhật trước thời điểm tạo, thẩm định hoàn tất mà thiếu kết quả, mã lỗi ở trạng thái không phải lỗi vận hành, mã kết quả không an toàn.
- [`ContractSigningPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/ContractSigningPersistenceIT.java) (`database_ShouldRejectSignedContract_WhenVersionIsInvalid`, `database_ShouldRejectContract_WhenSignedVersionIsMissing`): hợp đồng đã ký mà thiếu phiên bản, hoặc phiên bản sai định dạng, bị từ chối.
- [`SubmitApplicationPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/SubmitApplicationPersistenceIT.java): một chứng từ không được gắn hai lần vào cùng hồ sơ. Bản ghi idempotency `COMPLETED` phải có kết quả để phát lại.
- [`SecurityAuditEventMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/SecurityAuditEventMigrationIT.java): sự kiện audit có giá trị ngoài danh sách, thiếu trường bắt buộc hoặc payload không phải object đều bị từ chối.
- Phía Simulator, [`CoreTransactionMigrationIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/platform/persistence/core/CoreTransactionMigrationIT.java) và [`FeeRefundMigrationIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/platform/persistence/fee/FeeRefundMigrationIT.java): giao dịch Core có kết quả nửa vời hoặc lẫn lộn, hoàn phí không có khoản phí gốc, hoàn phí trùng mã, đều bị từ chối.

**`UPDATE` có điều kiện**
- [`DisbursementStartPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementStartPersistenceIT.java): hồ sơ không chuyển sang `DISBURSING` khi `version` cũ, khi chưa `APPROVED`, khi hợp đồng chưa ký, hoặc khi gọi lần hai với cùng `version`.
- [`DisbursementCompletionPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementCompletionPersistenceIT.java) và [`DisbursementFailurePersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementFailurePersistenceIT.java): hồ sơ chỉ sang `DISBURSED` hoặc `DISBURSEMENT_FAILED` khi đang `DISBURSING` và đúng `version`.
- [`DisbursementFeeRefundPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementFeeRefundPersistenceIT.java) (`recordFeeRefunded_ShouldRollBackTicket_WhenApplicationVersionChanges`): giao dịch và hồ sơ được cập nhật cùng nhau. Hồ sơ không khớp `version` thì giao dịch cũng rollback.

**Lớp domain**
- [`DisbursementTransactionTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/domain/DisbursementTransactionTest.java): hơn 30 test, kiểm tra constructor từ chối các trạng thái sai giống như database, ví dụ `constructor_ShouldRejectOperatorReview_WhenReasonDoesNotMatchStatus` và `constructor_ShouldRejectOperatorReview_WhenTransactionHoldsLease`.

**Java và database khớp nhau**
- [`JpaDisbursementTransactionStoreAdapterIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/JpaDisbursementTransactionStoreAdapterIT.java): vi phạm "một giao dịch cho mỗi hồ sơ" được dịch thành lỗi trùng (`insert_ShouldThrowDuplicate_WhenApplicationAlreadyHasTransaction`). Các vi phạm khác giữ nguyên lỗi gốc (`insert_ShouldKeepOriginalError_WhenFeeOperationIdIsUsedTwice`).

**Migration an toàn**
- [`ContractSigningMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/ContractSigningMigrationIT.java): dựng schema cũ có dữ liệu, rồi chạy migration. Dữ liệu hợp lệ thì nâng cấp được. Dữ liệu sai thì migration dừng **trước** khi thay ràng buộc (`migration_ShouldFailBeforeReplacingConstraint_WhenLegacyVersionIsInvalid`).
- [`DisbursementNextAttemptMigrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/DisbursementNextAttemptMigrationIT.java): giao dịch đang chờ hỏi Core có sẵn từ trước được điền thời điểm hỏi lại trong quá khứ. Giao dịch cũ vẫn giữ nguyên khi thêm các cột hoàn phí.

**Code chính**
- Migration của Saga: [`db/migration`](../../lending-saga-orchestrator/src/main/resources/db/migration), đặc biệt là [V8](../../lending-saga-orchestrator/src/main/resources/db/migration/V8__add_disbursement_claim_and_fee_result.sql), [V9](../../lending-saga-orchestrator/src/main/resources/db/migration/V9__add_disbursement_core_trace_and_reference.sql), [V11](../../lending-saga-orchestrator/src/main/resources/db/migration/V11__add_disbursement_fee_refund.sql) và [V12](../../lending-saga-orchestrator/src/main/resources/db/migration/V12__add_disbursement_operator_review.sql) cho giao dịch giải ngân
- Các câu `UPDATE` có điều kiện: [`LoanApplicationJpaRepository`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/persistence/loanapplication/LoanApplicationJpaRepository.java), [`DisbursementTransactionJpaRepository`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionJpaRepository.java)
- Đọc tên ràng buộc để dịch lỗi: [`ConstraintViolations`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/persistence/ConstraintViolations.java), [`JpaDisbursementTransactionStoreAdapter`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/persistence/disbursement/JpaDisbursementTransactionStoreAdapter.java)

## Giới hạn

- **`CHECK` chỉ kiểm từng dòng, không kiểm bước chuyển.** Thứ tự chuyển trạng thái được giữ bởi các câu `UPDATE` trong code. Một câu SQL viết tay vẫn có thể đưa giao dịch từ `INIT` thẳng lên `COMPLETED`, miễn là điền đủ các trường mà `COMPLETED` đòi hỏi.
- **Không có ràng buộc giữa hai bảng.** Ví dụ, "hồ sơ `DISBURSED` thì giao dịch phải `COMPLETED`" được giữ bằng việc cập nhật cả hai trong cùng một transaction ở code, không phải bằng ràng buộc của database.
- **Luật được viết ở hai nơi**, constructor Java và `CHECK`, nên phải sửa cùng nhau. Test với enum chỉ bảo vệ danh sách trạng thái, không bảo vệ mọi luật.
- **Thông số sản phẩm nằm trong `CHECK`:** số tiền vay từ 10 đến 100 triệu đồng, các kỳ hạn, tiền tệ `VND`, mã sản phẩm. Đổi sản phẩm phải viết migration mới.
- **Cột `expires_at` của bảng idempotency đã có ràng buộc nhưng chưa được dùng.** Chưa có job dọn bản ghi hết hạn.
