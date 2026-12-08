# Xử lý tranh chấp khi nhiều luồng cùng xử lý một bản ghi

**Tóm tắt**

- **Vấn đề:** nhiều worker hoặc nhiều request cùng ghi một bản ghi. Worker cũ bị treo rồi tỉnh lại có thể ghi đè kết quả mới.
- **Cách giải:** để database quyết định ai thắng: `FOR UPDATE SKIP LOCKED` để nhận việc, lease thay cho khóa dài, `UPDATE` có điều kiện về `version`, trạng thái và người giữ lease, ràng buộc `UNIQUE` chặn bản ghi trùng.
- **Bằng chứng:** integration test chạy nhiều luồng cùng lúc trên PostgreSQL thật, liệt kê ở mục Bằng chứng.

## Vấn đề

Hệ thống có hai nguồn tranh chấp:

- **Worker chạy nền.** Có thể chạy nhiều instance của saga orchestrator cùng lúc. Các worker giải ngân và thẩm định cùng quét một bảng việc cần làm. Nếu hai worker nhận cùng một giao dịch giải ngân, khách hàng có thể bị trừ phí hai lần hoặc được chuyển tiền hai lần.
- **Request trùng nhau.** Người dùng bấm hai lần, client tự gửi lại, hoặc hai thiết bị cùng thao tác. Hai request nộp hồ sơ, xác nhận giải ngân hoặc ký hợp đồng có thể đến gần như cùng lúc. Cả hai đều đọc thấy "chưa có", rồi cả hai cùng ghi.

Ngoài ra còn một tình huống khó hơn: một worker đang gọi hệ thống ngoài thì bị treo hoặc chậm. Worker khác nhận lại việc đó và làm tiếp. Sau đó worker cũ tỉnh lại và cố ghi kết quả cũ, đè lên kết quả mới.

## Cách giải

Nguyên tắc chung: **database quyết định ai thắng**, không để code Java tự kiểm tra rồi mới ghi.

**1. Nhận việc bằng `FOR UPDATE SKIP LOCKED`.** Worker chọn giao dịch cũ nhất đang chờ, rồi khóa dòng đó. Dòng nào đang bị worker khác khóa thì bỏ qua ngay, không đứng chờ. Giao dịch đã được chuyển cho người vận hành (`operator_review_reason` có giá trị) cũng bị bỏ qua.

```sql
SELECT id
FROM disbursement_transaction
WHERE (execution_status IN ('INIT', 'FEE_COLLECTED', 'CORE_DISBURSING', 'FEE_REFUNDING')
        OR (execution_status = 'CORE_TIMEOUT_UNKNOWN' AND next_attempt_at <= :now))
  AND (lease_until IS NULL OR lease_until <= :now)
  AND operator_review_reason IS NULL
ORDER BY created_at, id
FOR UPDATE SKIP LOCKED
LIMIT 1
```

**2. Lease thay cho khóa dài.** Transaction nhận việc rất ngắn. Nó khóa dòng, ghi `lease_owner` (worker nào giữ) và `lease_until` (giữ đến khi nào), rồi commit ngay. Lời gọi sang hệ thống phí hoặc Core Banking diễn ra **ngoài** transaction database. Nếu worker chết, khi lease hết hạn thì worker khác nhận lại được.

**3. Ghi kết quả có điều kiện (guarded update).** Mọi lần ghi kết quả đều là một lệnh `UPDATE` kèm điều kiện. Lệnh chỉ đổi dòng khi đủ cả bốn điều kiện: `version` đúng, trạng thái đúng, đúng worker đang giữ lease, và lease chưa hết hạn. Worker cũ mất lease sẽ cập nhật được 0 dòng, và kết quả cũ của nó bị bỏ qua thay vì ghi đè.

**4. Ràng buộc `UNIQUE` chặn request trùng.** Hai request cùng lúc có thể cùng vượt qua bước kiểm tra trong code. Lúc đó ràng buộc của database quyết định:
- `UNIQUE (principal_id, operation_type, idempotency_key)`: một khóa idempotency chỉ tạo một hồ sơ. Request thua nhận lại đúng kết quả của request thắng.
- `UNIQUE (loan_application_id)`: mỗi hồ sơ chỉ có một giao dịch giải ngân.
- Hệ thống phí giả lập dùng `ON CONFLICT DO NOTHING` theo mã thao tác phí. Một mã chỉ thu phí một lần.

**5. Optimistic locking.** Cột `version` tăng sau mỗi lần ghi. Cách này ngăn một luồng ghi đè dựa trên dữ liệu đã cũ, ví dụ khi ký hợp đồng trên một phiên bản hồ sơ đã bị thay đổi.

**6. Lease phải dài hơn lời gọi chậm nhất.** Lúc khởi động, ứng dụng kiểm tra rằng `lease-duration` dài hơn tổng của thời gian lấy token, thời gian chờ tối đa của lời gọi ngoài và khoảng an toàn để lưu kết quả. Cấu hình sai thì ứng dụng không khởi động.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| `synchronized` hoặc lock trong Java | Chỉ có tác dụng trong một instance. Chạy hai instance là hỏng. |
| `SELECT ... FOR UPDATE` không có `SKIP LOCKED` | Các worker xếp hàng chờ cùng một dòng thay vì mỗi worker làm một việc khác nhau. |
| Giữ transaction database suốt lời gọi ra ngoài | Lời gọi có thể mất nhiều giây. Khóa dòng và kết nối database bị giữ trong thời gian đó, kết nối dễ bị cạn. |
| Kiểm tra "đã tồn tại chưa" rồi mới insert | Hai request cùng kiểm tra trước khi một trong hai kịp ghi, nên cả hai đều insert. |
| Khóa phân tán bằng Redis hoặc dùng message broker | Thêm hạ tầng phải vận hành. Ở quy mô này PostgreSQL đã đủ. |

Lease không thể một mình đảm bảo an toàn. Worker cũ có thể đã thu phí thành công rồi mới bị mất lease. Vì vậy lease đi cùng hai thứ khác:
- guarded update chặn worker cũ ghi kết quả;
- mã thao tác phí và mã hoàn phí cố định. Khi worker mới gửi lại, hệ thống phí nhận ra là cùng một thao tác và không thu thêm lần nữa.

## Bằng chứng

Các test dưới đây chạy trên PostgreSQL thật bằng Testcontainers. Nhiều test dùng nhiều luồng và barrier (điểm hẹn để các luồng cùng xuất phát) để tạo tranh chấp thật.

**Worker nhận việc**
- [`DisbursementTransactionClaimConcurrencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionClaimConcurrencyIT.java): worker A nhận một giao dịch và giữ transaction chưa commit. Worker B phải nhận kết quả rỗng ngay lập tức, không bị chờ.
- [`DisbursementTransactionClaimIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionClaimIT.java): khi lease chưa hết hạn thì không ai nhận được giao dịch. Khi lease hết hạn thì worker khác nhận lại và tăng `attempt_count`. Giao dịch cũ nhất được nhận trước.

**Worker cũ mất lease**
- [`DisbursementTransactionResultIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionResultIT.java) và [`DisbursementTransactionCoreResultIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionCoreResultIT.java): sau khi worker khác đã nhận lại, worker cũ ghi kết quả bị từ chối. Chỉ worker đang giữ lease mới ghi được.
- [`DisbursementExecutionIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementExecutionIT.java) (`execute_ShouldNotSaveFeeReference_WhenLeaseEndedDuringFeeCall`): lease hết hạn trong lúc đang gọi thu phí, nên kết quả thu phí không được lưu.
- [`DisbursementWorkerRecoveryIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerRecoveryIT.java) (`poll_ShouldRetryRefundWithSavedId_WhenAnotherWorkerTakesOver`): worker dừng giữa lúc hoàn phí. Worker khác tiếp quản và gửi lại đúng mã hoàn phí cũ.
- [`UnderwritingExecutionLeaseSqlGuardIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/underwriting/UnderwritingExecutionLeaseSqlGuardIT.java): cùng cơ chế cho worker thẩm định. Lease hết hạn đúng thời điểm ghi thì lệnh `UPDATE` không đổi dòng nào.

**Request trùng nhau**
- [`SubmitApplicationConcurrencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/SubmitApplicationConcurrencyIT.java): hai request nộp hồ sơ cùng khóa idempotency, cả hai đều thấy "chưa có". Kết quả là chỉ một hồ sơ được tạo và request thua nhận lại kết quả của request thắng. Nếu nội dung hai request khác nhau thì request thua bị từ chối.
- [`ConfirmDisbursementConcurrencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementConcurrencyIT.java): nhiều request xác nhận giải ngân cùng lúc chỉ tạo một giao dịch giải ngân.
- [`ContractSigningConcurrencyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/ContractSigningConcurrencyIT.java): hai request ký hợp đồng cùng lúc chỉ tạo một chữ ký. Request ký trên phiên bản hồ sơ đã cũ bị từ chối.
- [`FeeCollectionConcurrencyIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/fee/FeeCollectionConcurrencyIT.java): phía hệ thống phí giả lập, nhiều lời gọi thu phí cùng mã thao tác chỉ lưu một kết quả.

**Code chính**
- Câu nhận việc và các lệnh ghi có điều kiện: [`DisbursementTransactionJpaRepository`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionJpaRepository.java)
- Worker nhận từng giao dịch ngay trước khi xử lý: [`DisbursementWorker`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorker.java)
- Kiểm tra độ dài lease lúc khởi động: [`DisbursementProviderConfigurationValidator`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/adapter/out/simulator/DisbursementProviderConfigurationValidator.java)

## Giới hạn

- **Worker dùng polling.** Việc mới phải chờ tối đa một chu kỳ quét mới được xử lý. Hệ thống không hướng sự kiện.
- **Mỗi lần chỉ nhận một giao dịch** (`LIMIT 1`). Cách này đơn giản và tránh việc giao dịch đã nhận bị hết lease khi còn đang xếp hàng, đổi lại thông lượng thấp hơn.
- **Lease dựa vào đồng hồ của ứng dụng.** Thời điểm hiện tại do ứng dụng truyền vào câu SQL, nên các instance phải có đồng hồ đồng bộ (NTP). Khoảng an toàn của lease chỉ bù được độ lệch nhỏ.
- **Chưa đo hiệu năng.** Test chứng minh tính đúng khi có tranh chấp. Chưa có load test với nhiều instance và khối lượng lớn.
