# Kiểm thử bằng lỗi có chủ đích: bật lỗi theo ý muốn, kiểm tra hệ thống phản ứng đúng

**Tóm tắt**

- **Vấn đề:** nhánh xử lý lỗi hiếm khi chạy lúc phát triển, và mỗi kiểu hỏng của hệ thống ngoài đòi một phản ứng khác nhau.
- **Cách giải:** phân loại lỗi thành dứt khoát, chưa rõ và lỗi phía mình, mỗi loại có một phản ứng cố định. Simulator bật được 9 loại lỗi, giống lỗi thật ở những chi tiết quan trọng.
- **Bằng chứng:** các demo [01](../demo/01-dashboard-degradation.md), [03](../demo/03-underwriting-outcomes.md), [05](../demo/05-disbursement.md), [06](../demo/06-core-unknown-outcome-recovery.md) và [07](../demo/07-core-rejection-fee-refund.md) chạy với lỗi bật thật và đối chiếu với nhật ký của Simulator.

## Vấn đề

Phần lớn code xử lý lỗi không bao giờ chạy khi phát triển, vì hệ thống ngoài trên máy dev luôn trả lời đúng và nhanh. Lỗi trong nhánh xử lý lỗi chỉ lộ ra trên môi trường thật, đúng lúc nó gây hại nhiều nhất.

Mỗi hệ thống ngoài có thể hỏng theo nhiều cách, và mỗi cách đòi một phản ứng khác nhau:

- **CRM không trả được tên khách.** Dashboard có nên báo lỗi cả trang không?
- **Core Banking không trả được số dư.** Có được hiện số dư bằng 0 không? Khách sẽ tưởng tài khoản hết tiền.
- **CIC không trả lời kịp.** Nên duyệt hồ sơ cho nhanh, hay từ chối cho chắc?
- **Dịch vụ phí từ chối, hoặc không phản hồi.** Hai trường hợp này có giống nhau không?
- **Core đã chuyển tiền, nhưng câu trả lời không về kịp.** Đây là trường hợp nguy hiểm nhất ([Không đoán khi không biết](unknown-outcome.md)).

Mock trong unit test giúp kiểm từng lớp, nhưng không chứng minh được cả chuỗi BFF, Saga, mạng và database phản ứng đúng khi một hệ thống thật hỏng.

## Cách giải

Nguyên tắc chung: **phân loại lỗi trước, rồi mỗi loại có một phản ứng cố định. Mọi phản ứng đều được kiểm bằng lỗi thật**, không chỉ bằng mock.

**1. Ba loại lỗi, ba cách phản ứng.**

| Loại | Ví dụ | Phản ứng |
|---|---|---|
| Câu trả lời nghiệp vụ dứt khoát | AML báo trúng danh sách cấm, Rule engine từ chối, dịch vụ phí từ chối, Core từ chối chuyển tiền | Đây là kết quả thật. Lưu lại và đi tới kết cục tương ứng (từ chối hồ sơ, giải ngân thất bại, hoàn phí). |
| Không rõ kết quả | Timeout, lỗi 5xx, response sai định dạng, mã tham chiếu trả về không khớp mã đã gửi | Không đoán. Dashboard dùng giá trị thay thế có đánh dấu. Thẩm định chuyển sang người xét duyệt. Với tiền, giữ nguyên trạng thái rồi hỏi lại hoặc thử lại với cùng mã. |
| Lỗi phía mình | Không lấy được token dịch vụ. Khi thẩm định: hệ thống ngoài từ chối xác thực (401, 403) hoặc từ chối request vì sai định dạng. | Không được che đi bằng giá trị thay thế. Ghi lỗi vận hành, log ERROR, giữ nguyên trạng thái nghiệp vụ. |

Lỗi phía mình thường là cấu hình sai hoặc lỗi code. Nếu bị biến thành giá trị thay thế như lỗi của hệ thống ngoài, dashboard sẽ âm thầm hiện "Dear customer" cho mọi khách hàng mà không ai phát hiện ra.

**2. Simulator bật lỗi theo ý muốn.** Simulator đóng vai mọi hệ thống ngoài và có một công tắc lỗi, lưu trong database của nó. Lỗi được bật bằng một lệnh:

```bash
scripts/tools/simulator-profile.sh set CORE_UNKNOWN_OUTCOME
```

Simulator hiện giả lập được 9 loại lỗi. Mỗi loại được nối với phản ứng mong đợi và demo chứng minh:

| Lỗi | Hệ thống bị ảnh hưởng | Phản ứng mong đợi | Demo |
|---|---|---|---|
| `CRM_UNAVAILABLE` | BFF, dashboard | Vẫn trả HTTP 200. Lời chào chung "Dear customer", đánh dấu `FALLBACK`. | [01](../demo/01-dashboard-degradation.md) |
| `CORE_BALANCE_UNAVAILABLE` | BFF, dashboard | Số dư là `null` với `balanceStatus = UNAVAILABLE`, không bao giờ là 0. | [01](../demo/01-dashboard-degradation.md) |
| `AML_HARD_HIT` | Saga, thẩm định | Hồ sơ `REJECTED` ngay, không gọi CIC, eKYC và Rule engine. | [03](../demo/03-underwriting-outcomes.md) |
| `CIC_TIMEOUT` | Saga, thẩm định | Hồ sơ `MANUAL_REVIEW`: không tự duyệt, cũng không tự từ chối. | [03](../demo/03-underwriting-outcomes.md) |
| `RULE_REJECT` | Saga, thẩm định | Hồ sơ `REJECTED` sau khi đã đi đủ bốn bước. | [03](../demo/03-underwriting-outcomes.md) |
| `FEE_DECLINED` | Saga, giải ngân | Giao dịch `FAILED`, hồ sơ `DISBURSEMENT_FAILED`, không gửi lệnh chuyển tiền. | [05](../demo/05-disbursement.md) |
| `FEE_UNAVAILABLE` | Saga, giải ngân | Không lưu gì. Thu phí lại sau với cùng mã thao tác. | [05](../demo/05-disbursement.md) |
| `CORE_UNKNOWN_OUTCOME` | Saga, giải ngân | Giao dịch `CORE_TIMEOUT_UNKNOWN`. Hỏi trạng thái theo mã cũ, không gửi lại lệnh. | [06](../demo/06-core-unknown-outcome-recovery.md) |
| `CORE_REJECTED` | Saga, giải ngân | Hoàn phí trước, rồi mới báo giải ngân thất bại. | [07](../demo/07-core-rejection-fee-refund.md) |

**3. Lỗi giả lập giống lỗi thật ở những chi tiết quan trọng.** Một lỗi giả lập quá "sạch" sẽ không bắt được lỗi khó.

- **`CORE_UNKNOWN_OUTCOME` thật sự chuyển tiền.** Simulator lưu và commit giao dịch, **rồi** mới chờ 5 giây trước khi trả lời. Thời gian chờ này dài hơn timeout của Saga (2 giây). Đúng tình huống nguy hiểm nhất: tiền đã đi, nhưng bên gửi không biết. Nếu Saga gửi lại lệnh, demo sẽ thấy hai giao dịch trong database của Simulator.
- **`CIC_TIMEOUT` ghi nhận lời gọi trước khi chờ.** Journal được commit trước, rồi Simulator giữ request 3 giây, lâu hơn thời gian Saga chờ. Vì vậy vẫn có bằng chứng CIC đã nhận lời gọi, dù Saga đã ngắt kết nối.
- **Lỗi chỉ áp cho lệnh mới.** `FEE_DECLINED` và `CORE_REJECTED` từ chối các lệnh **mới**. Gửi lại một mã cũ vẫn nhận đúng kết quả đã lưu, giống một hệ thống thật có chặn trùng ([Idempotency](idempotency.md)).

**4. Phản ứng của BFF: suy giảm có kiểm soát cho dữ liệu đọc, không tự thử lại cho lệnh ghi.**

- **Dashboard** gọi CRM và Core độc lập. Bên nào lỗi thì chỉ phần đó dùng giá trị thay thế, phần còn lại vẫn hiển thị. Response đánh dấu rõ phần nào là thay thế (`FALLBACK`, `UNAVAILABLE`), để ứng dụng di động hiển thị cho đúng. Mỗi lần mở dashboard, BFF chỉ gọi hệ thống đang lỗi đúng một lần.
- **Số dư không lấy được thì là `null`, không phải 0.** Số 0 là một giá trị có nghĩa: tài khoản hết tiền. Dùng 0 làm giá trị thay thế là đưa thông tin sai cho khách.
- **Response từ Core trông như thành công nhưng sai** (thiếu số tiền, số tiền âm, sai loại tiền, sai số tài khoản) cũng bị coi là không lấy được số dư, không được hiển thị.
- **Lệnh ghi sang Saga (nộp hồ sơ, ký hợp đồng, xác nhận giải ngân)** chỉ gửi đúng một lần, không tự thử lại. Saga có thể đã commit trước khi kết nối đứt. Client gửi lại với cùng idempotency key là cách an toàn để biết kết quả.

**5. Phản ứng của Saga khi thẩm định: không rõ thì giao cho người.**

- Timeout, 5xx hay response sai từ AML, CIC, eKYC hoặc Rule engine đều thành kết quả `UNCERTAIN`. Hồ sơ chuyển `MANUAL_REVIEW` và dừng, không gọi các bước sau.
- Lỗi phía mình (không có token, bị từ chối xác thực, request bị từ chối) thành lỗi vận hành. Lượt thẩm định ghi `OPERATIONAL_FAILED` kèm một mã lỗi an toàn, nhưng hồ sơ **vẫn giữ `PENDING_EVALUATION`**: khách không bị từ chối oan vì lỗi cấu hình của hệ thống.
- Worker chết giữa chừng nhiều lần thì lượt thẩm định dừng ở `OPERATIONAL_FAILED` sau 3 lần nhận việc, không lặp vô hạn.

Phản ứng của Saga khi giải ngân được trình bày ở [Không đoán khi không biết](unknown-outcome.md) và [Saga bù trừ](saga-compensation.md).

**6. Mỗi lần kiểm đều có nguồn đối chứng độc lập.** Simulator ghi lại mọi lời gọi nó nhận được vào journal riêng. Sau khi bật lỗi, demo không chỉ đọc dữ liệu Saga tự ghi mà còn hỏi phía bên kia, ví dụ "Core đã nhận bao nhiêu lệnh chuyển tiền với mã này?", hay "sau khi AML từ chối, CIC có bị gọi không?". Mỗi demo đặt công tắc về `NONE` khi bắt đầu và khi kết thúc.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Chỉ kiểm nhánh lỗi bằng mock trong unit test | Không chứng minh được cả chuỗi phản ứng đúng qua mạng thật, timeout thật và database thật. Mock cũng dễ "sạch" hơn lỗi thật, ví dụ không mô phỏng được Core đã chuyển tiền nhưng câu trả lời không về. |
| Mọi lỗi của hệ thống ngoài đều trả lỗi cho client | Một CRM chậm làm cả dashboard hỏng, dù số dư vẫn lấy được bình thường. |
| Mọi lỗi đều dùng giá trị thay thế | Lỗi cấu hình (token, quyền) bị che đi. Hệ thống trông vẫn chạy, nhưng mọi khách hàng đều nhận dữ liệu thay thế. |
| Hiện số dư bằng 0 khi không lấy được | Khách tưởng tài khoản hết tiền. 0 là một giá trị thật, không phải "không biết". |
| Timeout khi thẩm định thì tự duyệt, hoặc tự từ chối | Tự duyệt là cho vay khi chưa kiểm tín dụng. Tự từ chối là từ chối oan một khách đủ điều kiện. Chuyển cho người xét duyệt là kết cục an toàn duy nhất. |
| BFF tự thử lại khi gửi lệnh sang Saga bị đứt kết nối | Saga có thể đã thực hiện lệnh. Thử lại mà không có cơ chế chặn trùng có thể tạo hai hồ sơ. Việc gửi lại thuộc về client, với cùng idempotency key. |

## Bằng chứng

**Demo chạy cả ba ứng dụng với lỗi bật thật**
- [Demo 01](../demo/01-dashboard-degradation.md): CRM lỗi, rồi Core không trả được số dư. Dashboard vẫn trả 200, đánh dấu đúng phần thay thế, và chỉ gọi hệ thống lỗi một lần.
- [Demo 03](../demo/03-underwriting-outcomes.md): AML trúng danh sách cấm, CIC timeout, Rule engine từ chối. Journal của Simulator cho thấy các bước sau không bị gọi khi đã dừng sớm.
- [Demo 05](../demo/05-disbursement.md), [06](../demo/06-core-unknown-outcome-recovery.md), [07](../demo/07-core-rejection-fee-refund.md): phí bị từ chối hoặc tạm lỗi, Core không trả lời rõ kết quả, Core từ chối chuyển tiền.

**BFF**
- [`DashboardProviderAdaptersTest`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/dashboard/adapter/out/DashboardProviderAdaptersTest.java): CRM và Core timeout, trả 5xx, trả JSON sai, hay trả response trông như thành công nhưng sai (thiếu số tiền, số tiền âm, sai loại tiền, sai số tài khoản) đều thành "không lấy được". `readBalance_whenServiceTokenIsUnavailable_shouldNotConvertFailureToFallback`: lỗi token **không** bị biến thành giá trị thay thế.
- [`DashboardFallbackWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/dashboard/adapter/in/web/DashboardFallbackWebIT.java) và [`DashboardBalanceUnavailableWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/dashboard/adapter/in/web/DashboardBalanceUnavailableWebIT.java): qua HTTP thật, CRM lỗi thì vẫn có số dư và lời chào chung; Core lỗi thì số dư là `null`.

**Saga khi thẩm định**
- [`SimulatorRestProviderAdaptersTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/underwriting/adapter/out/simulator/SimulatorRestProviderAdaptersTest.java): CIC timeout, HTTP 500, response sai định dạng, mã tham chiếu không khớp, trường lạ trong response đều thành `UNCERTAIN`. Bị từ chối token hoặc request thì thành lỗi vận hành.
- [`SimulatorRuleEvaluationAdapterTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/underwriting/adapter/out/simulator/SimulatorRuleEvaluationAdapterTest.java): Rule engine qua gRPC không phản hồi thì chuyển xét duyệt thủ công. Bị từ chối xác thực thì thành lỗi vận hành.
- [`UnderwritingOrchestrationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/underwriting/application/service/UnderwritingOrchestrationIT.java): AML, CIC hay eKYC không rõ kết quả thì `MANUAL_REVIEW` và dừng. `execute_ShouldKeepApplicationPending_WhenProviderOperationFails`: lỗi vận hành không đổi trạng thái hồ sơ.
- [`UnderwritingExecutionPersistenceIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/UnderwritingExecutionPersistenceIT.java) (`claimNext_ShouldPersistOperationalFailure_WhenAttemptLimitIsExceeded`): vượt số lần nhận việc thì dừng ở lỗi vận hành.

**Simulator: lỗi giả lập giống lỗi thật**
- [`CoreUnknownOutcomeIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/core/CoreUnknownOutcomeIT.java) (`disburse_ShouldCommitBeforeAnswering_WhenUnknownOutcomeIsActive`): giao dịch đã được commit trước khi Simulator trả lời chậm.
- [`CicTimeoutIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/cic/CicTimeoutIT.java) (`cic_ShouldExceedClientDeadlineAndKeepJournal_WhenTimeoutProfileIsActive`): CIC trả lời trễ hơn thời gian chờ của bên gọi, nhưng journal vẫn còn. Tắt lỗi thì CIC trả lời bình thường trở lại.
- [`SimulatorFaultProfileServiceIT`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/fault/SimulatorFaultProfileServiceIT.java): bật, tắt và lưu công tắc lỗi; từ chối tên lỗi không có.

**Code chính**
- Danh sách lỗi giả lập: [`SimulatorFaultProfile`](../../external-systems-simulator/src/main/java/com/digitalbank/lending/simulator/fault/SimulatorFaultProfile.java)
- Dashboard dùng giá trị thay thế: [`DashboardService`](../../lending-bff-gateway/src/main/java/com/digitalbank/lending/bff/dashboard/application/DashboardService.java)
- Thẩm định phân loại kết quả: [`UnderwritingOrchestrationService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/underwriting/application/service/UnderwritingOrchestrationService.java)
- Core giả lập commit trước khi trả lời chậm: [`CoreDisbursementController`](../../external-systems-simulator/src/main/java/com/digitalbank/lending/simulator/core/CoreDisbursementController.java)

## Giới hạn

- **Dashboard chưa tách lỗi xác thực khỏi lỗi của hệ thống ngoài.** Khi CRM hoặc Core trả 401, 403, BFF vẫn coi là hệ thống đó không khả dụng và dùng giá trị thay thế. Chỉ lỗi lấy token dịch vụ mới làm dashboard trả lỗi. Thẩm định thì đã tách hai loại này.
- **Hai lỗi đã khai báo nhưng chưa được cài đặt.** `DMS_UNAVAILABLE` và `UNDERWRITING_PROVIDER_UNAVAILABLE` có trong enum, nhưng chưa hệ thống giả lập nào phản ứng với chúng. Bật chúng lên thì Simulator vẫn trả lời bình thường.
- **Một công tắc chung cho tất cả.** Mỗi lúc chỉ bật được một lỗi, và lỗi áp cho mọi request. Chưa giả lập được lỗi theo tỉ lệ, lỗi chập chờn, lỗi chỉ với một khách hàng, hay hai hệ thống cùng hỏng. Vì vậy cũng không chạy được hai demo cùng lúc.
- **Lỗi được giả lập ở tầng ứng dụng** (mã HTTP, mã gRPC, độ trễ), chưa ở tầng mạng như mất gói, kết nối bị reset hay DNS lỗi. Dự án không dùng công cụ như Toxiproxy.
- **Chưa có circuit breaker.** Khi một hệ thống ngoài hỏng kéo dài, mỗi request vẫn gọi nó một lần và chờ hết timeout, chưa có cơ chế ngừng gọi tạm thời.
- **Thời gian chờ và độ trễ là giá trị cố định trong cấu hình.** Chưa có thử nghiệm tải kết hợp với lỗi.
