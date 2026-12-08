# Bảo mật và audit: đúng người, đúng nơi gọi, có dấu vết khi bị từ chối

**Tóm tắt**

- **Vấn đề:** khách thao tác trên hồ sơ của người khác, client tự khai dữ liệu mà backend phải quyết định, token bị dùng sai chỗ, và lần bị từ chối không để lại dấu vết.
- **Cách giải:** danh tính chỉ lấy từ JWT, mỗi endpoint một scope, Saga chỉ tin token của BFF, không phải chủ hồ sơ thì trả 404. Mỗi lần từ chối vì sai chủ hồ sơ, sai trạng thái hoặc số tiền bị sửa đều ghi audit; không ghi được audit thì trả 500.
- **Bằng chứng:** [Demo 04](../demo/04-contract-signing-security.md): ký hồ sơ của người khác, ký khi chưa được duyệt, ký với OTP sai. Mỗi trường hợp có câu truy vấn kiểm tra bảng audit.

## Vấn đề

Một hồ sơ vay chứa thông tin cá nhân, số tiền được duyệt và lệnh chuyển tiền. Các rủi ro cụ thể:

- **Thao tác trên hồ sơ của người khác.** Khách A biết hoặc đoán được ID hồ sơ của khách B, rồi đọc, ký hợp đồng hay xác nhận giải ngân hồ sơ đó.
- **Client tự khai thông tin mà backend phải quyết định.** Ví dụ gửi kèm mã khách hàng, chủ của chứng từ, trạng thái hồ sơ, hoặc sửa số tiền giải ngân cao hơn số được duyệt.
- **Token đúng nhưng dùng sai chỗ.** Token của khách gọi thẳng vào API nội bộ của Saga, hoặc token cấp cho một service khác được dùng để gọi BFF.
- **Lộ dữ liệu nhạy cảm qua log hoặc database:** token, secret, OTP.
- **Không có dấu vết khi bị tấn công.** Hoặc có ghi dấu vết, nhưng ghi thất bại mà không ai biết.

## Cách giải

Nguyên tắc chung: **mặc định từ chối, và chỉ tin những gì đã được kiểm tra.**

**1. Danh tính chỉ lấy từ JWT đã kiểm tra.** BFF chỉ chấp nhận token ký bằng RS256, đúng issuer, có audience của BFF, có `sub` và claim `cifCode` đúng định dạng. Mã khách hàng không bao giờ lấy từ body hay tham số của request. JSON được đọc ở chế độ chặt (`fail-on-unknown-properties`): body nộp hồ sơ chỉ có dữ liệu nghiệp vụ do khách nhập. Gửi thêm trường lạ, ví dụ trường chủ chứng từ khi upload, thì request bị từ chối trước khi gọi sang Saga.

**2. Mỗi endpoint cần một scope riêng, đường dẫn không khai báo thì bị chặn.** Ví dụ `lending.contract.sign` để ký hợp đồng, `lending.disbursement.confirm` để xác nhận giải ngân. Thiếu scope thì BFF trả 403 ngay, không gọi sang Saga. Mọi đường dẫn không có trong danh sách đều bị chặn (`anyRequest().denyAll()`).

**3. Saga chỉ tin BFF.** API nội bộ của Saga yêu cầu token có audience của Saga, `azp` (client đã xin token) đúng là BFF, và scope `lending.saga.invoke`. Token của khách gọi thẳng vào Saga bị trả 403, nên các header danh tính `X-Customer-Subject` và `X-Customer-Cif-Code` chỉ được tin khi đi cùng token của BFF. BFF và Saga không chuyển tiếp token của khách. Mỗi bên tự lấy token dịch vụ (client credentials) với scope riêng cho từng nơi nhận. Token của người vận hành được tách hẳn (audience riêng, role `LENDING_OPERATIONS`, scope riêng) và Saga đã kiểm tra được, nhưng hiện chưa có API nghiệp vụ nào cho vận hành dùng.

**4. Kiểm tra chủ hồ sơ trước mọi thứ khác, và trả về 404 giống như hồ sơ không tồn tại.** Khách phải khớp cả `sub` lẫn mã CIF. Không phải chủ thì nhận đúng response của "không tìm thấy", nên người lạ không dò được ID nào có thật, hồ sơ đang ở trạng thái gì hay số tiền bao nhiêu. Khi ký hợp đồng, thứ tự là: kiểm tra chủ hồ sơ, kiểm tra trạng thái, rồi mới kiểm tra OTP, cuối cùng mới ghi. Lệnh ghi chữ ký kiểm tra lại chủ hồ sơ một lần nữa ngay trong câu truy vấn.

**5. Số tiền do backend quyết định.** Khi xác nhận giải ngân, Saga so số tiền client gửi với số tiền được duyệt đã lưu. Lệch thì từ chối và ghi audit `APPROVED_AMOUNT_TAMPERING`. Số tiền chuyển đi luôn lấy từ dữ liệu của Saga, không lấy từ request.

**6. OTP không bao giờ được lưu.** OTP được so bằng `MessageDigest.isEqual`, cách so sánh không dừng sớm ở byte khác đầu tiên, để thời gian phản hồi không tiết lộ OTP đúng được bao nhiêu ký tự. Mảng byte chứa OTP được xóa ngay sau khi so. Lệnh ghi xuống database không có trường OTP, điều này được ArchUnit kiểm tra. `toString()` của lệnh ký che OTP, và BFF không trả lại giá trị OTP trong response lỗi.

**7. Mỗi lần từ chối vì lý do bảo mật đều để lại dấu vết.** Saga ghi vào bảng `security_audit_event` khi gặp: sai chủ hồ sơ, sai trạng thái, hợp đồng đã ký ở phiên bản khác, hoặc số tiền bị sửa.

- Giá trị trong bảng là một bộ từ vựng đóng, được ràng buộc `CHECK` chặn. Bảng không lưu token, OTP, CIF hay body của request.
- Sự kiện được ghi trong một transaction ngắn riêng và commit **trước** khi trả lỗi cho client. Lệnh ghi bắt buộc chạy ngoài transaction nghiệp vụ, nên không bị rollback cùng nghiệp vụ.
- Nếu không ghi được audit, request trả 500 và không có thay đổi nào. Hệ thống không lặng lẽ bỏ qua dấu vết.
- Port lưu audit chỉ có method `append`, không có sửa, xóa hay đọc tất cả. Điều này cũng được ArchUnit kiểm tra.
- Những trường hợp bình thường không bị ghi audit, để audit không bị nhiễu: gửi lại đúng request đã thành công, hoặc thua một request đồng thời.

**8. Log không chứa bí mật.** Lớp `SensitiveValueMasker` ở BFF và Saga che Bearer token, client secret, password và các header `Authorization`, `Cookie`. Đây chỉ là lưới an toàn: ngay từ đầu, code không log body, token hay message gốc của exception.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Trả 403 khi khách không phải chủ hồ sơ | 403 cho biết hồ sơ có tồn tại. Người lạ thử lần lượt các ID là dò được hồ sơ nào có thật. |
| Nhận mã khách hàng trong body hoặc header từ client | Client đổi một giá trị là giả danh được người khác. |
| Chuyển tiếp token của khách sang Saga | Saga không phân biệt được request đến từ BFF hay từ người cầm token bị lộ. Token đó còn dùng được ở mọi service chấp nhận nó. |
| Kiểm tra OTP trước khi kiểm tra chủ hồ sơ | Người lạ dùng endpoint ký hợp đồng của hồ sơ khác để dò OTP. |
| Ghi audit chung transaction với nghiệp vụ | Khi request bị từ chối, transaction rollback và audit mất theo, đúng lúc cần dấu vết nhất. |
| Ghi audit kiểu "được thì tốt", lỗi thì bỏ qua | Lỗi ghi audit không ai biết. Khi điều tra mới phát hiện thiếu dấu vết. |
| Bỏ qua trường lạ trong JSON (mặc định của Jackson) | Client gửi `status` hay chủ chứng từ mà không bị báo lỗi, rồi tưởng giá trị đó được dùng. Lỗi tích hợp bị che đi. |

## Bằng chứng

Các integration test chạy trên PostgreSQL thật bằng Testcontainers.

**Demo chạy cả ba ứng dụng**
- [Demo 04: ký hợp đồng an toàn](../demo/04-contract-signing-security.md): khách khác ký hồ sơ không phải của mình, ký khi hồ sơ chưa được duyệt, ký với OTP sai. Mỗi trường hợp có câu truy vấn kiểm tra bảng audit.
- [Demo 05: giải ngân](../demo/05-disbursement.md): xác nhận giải ngân khi chưa ký hợp đồng, hoặc với số tiền khác số được duyệt, đều bị từ chối và ghi audit.

**Token và phân quyền**
- [`BffJwtValidatorTest`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/platform/security/jwt/BffJwtValidatorTest.java): token sai audience, thiếu `cifCode` hoặc `cifCode` sai định dạng đều bị từ chối.
- [`ConfirmDisbursementWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/loanapplication/adapter/in/web/ConfirmDisbursementWebIT.java) (`confirm_ShouldDenyOtherScopesBeforeSaga_WhenConfirmScopeIsMissing`, `confirm_ShouldNotOpenOtherRoutes_WhenOnlyConfirmScopeIsPresent`): thiếu scope thì bị chặn trước khi gọi Saga. Có scope này cũng không mở được đường dẫn khác.
- [`SagaSecurityFoundationIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/security/SagaSecurityFoundationIT.java): API nội bộ từ chối token của khách, token sai `azp`, token thiếu scope. API người vận hành từ chối token dịch vụ và token thiếu role.
- [`InternalSubmitApplicationSecurityWebIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/adapter/in/web/InternalSubmitApplicationSecurityWebIT.java) (`submit_ShouldReturnForbiddenAndCreateNoState_WhenTokenIsCustomerToken`): token của khách gọi thẳng vào Saga nhận 403 và không có dữ liệu nào được tạo.

**Chủ hồ sơ và dữ liệu do backend quyết định**
- [`LoanApplicationOwnershipAuditIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/LoanApplicationOwnershipAuditIT.java) (`sign_ShouldHideExistenceAndAuditOnlyWrongOwnerBeforeOtp`): người lạ nhận 404 giống hồ sơ không tồn tại, có một sự kiện audit, và OTP không hề được kiểm tra.
- [`ContractSigningSafetyIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/ContractSigningSafetyIT.java): sai chủ, sai trạng thái, OTP sai hay dịch vụ OTP không phản hồi đều để nguyên dòng dữ liệu. `database_ShouldContainNoOtpStorage_WhenMigrationsHaveCompleted` kiểm tra schema không có chỗ nào lưu OTP.
- [`ConfirmDisbursementServiceTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementServiceTest.java) (`confirm_ShouldAuditTamperingAndReject_WhenAmountIsNotTheApprovedAmount`, `confirm_ShouldReturnNotFoundNotConflict_WhenStrangerSendsToNotApprovedApplication`): số tiền bị sửa thì ghi audit và từ chối. Người lạ nhận 404 chứ không phải 409, nên không biết được trạng thái hồ sơ.
- [`DocumentUploadWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/document/adapter/in/web/DocumentUploadWebIT.java) (`upload_ShouldRejectClientOverride_WhenOwnerFieldIsAdded`) và [`SubmitLoanApplicationJsonContractWebIT`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/loanapplication/adapter/in/web/SubmitLoanApplicationJsonContractWebIT.java) (`submit_ShouldRejectUnknownFieldWithoutCallingSaga`): client gửi thêm trường chủ chứng từ hoặc trường lạ thì bị từ chối.

**Audit**
- [`LoanApplicationStateAuditIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/LoanApplicationStateAuditIT.java): sai trạng thái và xung đột phiên bản hợp đồng có audit. Gửi lại đúng phiên bản đã ký thì không có audit.
- [`LoanApplicationAuditFailureIT`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/internal/LoanApplicationAuditFailureIT.java): khi không ghi được audit, request trả 500, OTP không được kiểm tra và dữ liệu giữ nguyên.
- [`SagaArchitectureTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/architecture/SagaArchitectureTest.java) (`securityAuditStorePort_ShouldExposeAppendOnly_WhenMethodsAreListed`) và [`LoanApplicationArchitectureTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/architecture/LoanApplicationArchitectureTest.java) (`persistence_command_must_not_contain_otp`, `web_must_not_record_security_audit_directly`): port audit chỉ cho thêm. Lệnh ghi xuống database không chứa OTP. Controller không tự ghi audit.

**Log và bí mật**
- [`SensitiveValueMaskerTest` của BFF](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/platform/logging/SensitiveValueMaskerTest.java) và [của Saga](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/logging/SensitiveValueMaskerTest.java): token, client secret và password bị che.
- [`SignLoanContractCommandTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/loanapplication/api/SignLoanContractCommandTest.java) (`toString_ShouldRedactOtpAndTrustedCustomerIdentity`): in lệnh ký ra log không làm lộ OTP hay danh tính khách.

**Code chính**
- Kiểm tra JWT và scope của BFF: [`BffSecurityConfiguration`](../../lending-bff-gateway/src/main/java/com/digitalbank/lending/bff/platform/security/BffSecurityConfiguration.java)
- Điều kiện token của BFF và của người vận hành khi gọi Saga: [`SagaTokenAuthorizationManagers`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/platform/security/SagaTokenAuthorizationManagers.java)
- Thứ tự kiểm tra khi ký hợp đồng: [`SignLoanContractService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/loanapplication/internal/SignLoanContractService.java)
- Kiểm tra chủ hồ sơ và số tiền khi giải ngân: [`ConfirmDisbursementService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementService.java)
- Ghi audit trong transaction riêng: [`RecordSecurityAuditEventService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/audit/internal/RecordSecurityAuditEventService.java)
- Bảng audit và ràng buộc: [`V6__create_security_audit_event.sql`](../../lending-saga-orchestrator/src/main/resources/db/migration/V6__create_security_audit_event.sql)

## Giới hạn

- **OTP là giá trị cố định trong cấu hình.** Chưa có nhà cung cấp OTP thật, chưa giới hạn số lần nhập sai, chưa khóa tạm. OTP sai chỉ được ghi log WARN, không ghi audit.
- **Audit chỉ ghi các lần bị từ chối và chỉ ở Saga.** Thao tác thành công không có audit. Những request BFF chặn sớm (thiếu scope, JSON sai) chỉ có trong log.
- **"Chỉ cho thêm" mới được đảm bảo ở mức code.** User database của ứng dụng vẫn có quyền `UPDATE` và `DELETE` trên mọi bảng, kể cả bảng audit. Chưa có trigger hay tài khoản riêng chỉ có quyền thêm.
- **Các ứng dụng gọi nhau bằng HTTP thường** trong môi trường local, chưa có TLS hay mTLS.
- **Chưa có cảnh báo** khi số sự kiện audit tăng bất thường, ví dụ một tài khoản liên tục thử ID của người khác.
