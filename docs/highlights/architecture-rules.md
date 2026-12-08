# Kiến trúc được kiểm tra tự động: hexagonal và ArchUnit

**Tóm tắt**

- **Vấn đề:** ranh giới kiến trúc bị phá dần qua từng commit, trong khi nhiều đảm bảo nghiệp vụ ở các tài liệu highlight khác dựa vào chính các ranh giới đó.
- **Cách giải:** chia module theo kiến trúc hexagonal và viết ranh giới thành 93 luật ArchUnit chạy cùng unit test, trong đó có nhóm luật giữ trực tiếp các đảm bảo nghiệp vụ. Các service quan trọng còn tự kiểm tra transaction lúc chạy.
- **Bằng chứng:** chính các test kiến trúc: vi phạm thì build hỏng, kèm tên class và dòng phụ thuộc sai.

## Vấn đề

Sơ đồ kiến trúc thường đúng vào ngày được vẽ, rồi lệch dần theo từng commit. Ranh giới bị phá theo những cách rất bình thường:

- controller gọi thẳng repository "cho nhanh";
- class domain import annotation của JPA;
- worker ghi trạng thái bằng repository, bỏ qua câu `UPDATE` có điều kiện;
- adapter gọi dịch vụ phí tự đổi trạng thái giao dịch, thay vì chỉ trả kết quả;
- kiểu dữ liệu sinh từ file `.proto` lan vào tầng nghiệp vụ;
- ai đó thêm `@Transactional` bao quanh service điều phối, để transaction database mở suốt lúc gọi Core qua mạng;
- thêm `@Retryable` vào thao tác nộp hồ sơ, làm một lệnh có thể được thực hiện hai lần.

Code review không bắt được hết những lỗi này, nhất là khi code nhiều lên. Trong dự án này, nhiều đảm bảo ở các tài liệu highlight khác dựa vào ranh giới. Ví dụ, "mọi kết quả đều được ghi bằng `UPDATE` có điều kiện" ([Xử lý tranh chấp](concurrency-control.md)) chỉ đúng khi không có code nào ghi vòng qua port lưu trữ. "Lời gọi ra ngoài nằm ngoài transaction" ([Saga bù trừ](saga-compensation.md)) chỉ đúng khi không ai thêm `@Transactional` vào service điều phối.

## Cách giải

Nguyên tắc chung: **ranh giới nào quan trọng thì viết thành test**, chạy cùng unit test ở mỗi lần build.

**1. Mỗi module chia theo kiến trúc hexagonal.** Nghiệp vụ nằm ở giữa và không biết gì về web, database hay giao thức gọi ra ngoài. Mọi thứ bên ngoài đi qua port (interface) do tầng nghiệp vụ định nghĩa. Ví dụ module giải ngân của Saga:

```text
disbursement/
├── domain/                  DisbursementTransaction, trạng thái, luật nghiệp vụ thuần
├── application/
│   ├── port/in/             use case cho controller và worker gọi vào
│   ├── port/out/            CollectDisbursementFeePort, DisburseThroughCorePort,
│   │                        RefundDisbursementFeePort, DisbursementTransactionStorePort
│   └── service/             điều phối các bước giải ngân
├── adapter/
│   ├── in/web/              controller nhận lệnh xác nhận giải ngân
│   ├── in/worker/           worker quét và nhận giao dịch
│   └── out/simulator/       client REST và gRPC gọi dịch vụ phí, Core
└── api/                     phần module khác được phép dùng
```

```mermaid
flowchart LR
    Web["Controller"] --> In["Port vào<br/>(use case)"]
    Worker["Worker"] --> In
    In --> Svc["Service điều phối<br/>+ domain"]
    Svc --> Out["Port ra"]
    Out --> Fee["Adapter dịch vụ phí<br/>(gRPC)"]
    Out --> Core["Adapter Core<br/>(REST)"]
    Out --> Db["Adapter PostgreSQL<br/>(UPDATE có điều kiện)"]
```

**2. Ranh giới được viết thành test bằng ArchUnit.** ArchUnit đọc bytecode của ứng dụng và kiểm tra các luật về phụ thuộc, annotation và tên class. Có hơn 90 luật trong 5 file test, chạy cùng unit test. Vi phạm thì build hỏng, kèm tên class và dòng phụ thuộc sai. Một luật trông như sau:

```java
// Service điều phối giải ngân không được mở transaction,
// vì nó gọi dịch vụ phí và Core qua mạng.
static final ArchRule disbursement_orchestration_must_not_be_transactional =
        noClasses()
                .that().haveSimpleName("DisbursementOrchestrationService")
                .should().beAnnotatedWith(Transactional.class)
                .allowEmptyShould(true);
```

**3. Các nhóm luật.**

| Nhóm | Luật tiêu biểu |
|---|---|
| Tầng | Domain không phụ thuộc Spring Web, Spring Data, JPA hay Hibernate. Tầng application không phụ thuộc HTTP hay client gọi ra ngoài. Controller và worker không gọi thẳng repository hay client của hệ thống ngoài. |
| Module | Module khác chỉ được dùng `api` hoặc port, không dùng phần cài đặt bên trong. `loanapplication` không phụ thuộc `disbursement`, nên phụ thuộc chỉ đi một chiều. Phần cài đặt của audit không được dùng từ ngoài module. Trong Simulator, mỗi hệ thống giả lập không phụ thuộc hệ thống khác. |
| Ứng dụng | Không ứng dụng nào import code của ứng dụng khác. BFF không truy cập database. Simulator không được có các khái niệm nghiệp vụ cho vay như hồ sơ vay, giải ngân hay idempotency: nó chỉ đóng vai hệ thống bên ngoài. |
| Kiểu sinh từ `.proto` | Kiểu gRPC của dịch vụ phí và rule engine chỉ nằm trong adapter tương ứng. Các adapter REST của Simulator không dùng kiểu gRPC. Model wire của BFF không được `public`. |
| Đảm bảo tính đúng của nghiệp vụ | Xem điểm 4. |
| Chống mẫu xấu | Cấm package kỹ thuật dùng chung toàn ứng dụng (`controller`, `service`, `repository`, `util`, `helper`, `common`). Cấm class tên `SagaService` và `SimulatorService` (một service làm mọi thứ), `GenericMockService`. Cấm WebFlux, Spring Statemachine, Temporal và Camunda. |

**4. Luật bảo vệ tính đúng của nghiệp vụ.** Đây là nhóm làm ArchUnit có giá trị hơn một bộ luật "đặt file đúng thư mục". Mỗi luật giữ một đảm bảo đã trình bày ở tài liệu highlight khác:

| Luật | Giữ đảm bảo nào |
|---|---|
| `disbursement_orchestration_must_not_be_transactional`, `underwriting_orchestration_must_not_be_transactional` | Lời gọi ra ngoài nằm ngoài transaction database. Không có transaction nào giữ kết nối database suốt lúc chờ Core, và không ai tưởng rollback xóa được một lệnh chuyển tiền đã gửi. |
| `workers_must_not_update_state_through_persistence_directly` | Worker chỉ ghi qua port, nên mọi lần ghi đều là `UPDATE` có điều kiện về `version`, trạng thái và lease. |
| `disbursement_provider_adapters_must_not_change_ticket_state` | Adapter gọi dịch vụ phí và Core chỉ trả về kết quả. Quyết định trạng thái tiếp theo nằm ở một chỗ duy nhất là service điều phối. |
| `disbursement_core_must_not_depend_on_service_token` | Tầng nghiệp vụ giải ngân không biết gì về token. Lấy token là việc của adapter. |
| `loan_application_must_not_retry_methods` | Không thao tác nào trên hồ sơ vay được tự động thử lại bằng annotation, vì thử lại một lệnh có thể làm nó được thực hiện hai lần. |
| `security_audit_service_must_not_own_transaction`, `security_audit_transaction_public_methods_must_be_transactional` | Audit được ghi trong transaction ngắn riêng, không dính vào transaction nghiệp vụ ([Bảo mật và audit](security-audit.md)). |
| `securityAuditStorePort_ShouldExposeAppendOnly_WhenMethodsAreListed` | Port lưu audit chỉ có thao tác thêm. |
| `persistence_command_must_not_contain_otp` | Lệnh ghi chữ ký xuống database không có trường nào chứa OTP. |

**5. Luật tĩnh đi kèm kiểm tra lúc chạy.** ArchUnit chỉ thấy annotation trên class. Nó không biết một class khác có mở transaction rồi mới gọi vào service hay không. Vì vậy các service quan trọng còn tự kiểm tra lúc chạy, bằng `TransactionSynchronizationManager.isActualTransactionActive()`, và từ chối chạy nếu đã ở trong một transaction: `DisbursementOrchestrationService`, `ConfirmDisbursementService`, `SignLoanContractService` và `RecordSecurityAuditEventService`. Luật tĩnh chặn lỗi lúc build, kiểm tra lúc chạy chặn những gì luật tĩnh không thấy.

**6. Tên luật và chú thích là tài liệu.** Mỗi luật có tên đọc được như một câu, ví dụ `loanapplication_must_not_depend_on_disbursement`, và nhiều luật có Javadoc giải thích lý do. Người mới đọc file test là biết những ranh giới nào không được phá, và vì sao.

## Vì sao không làm cách đơn giản hơn

| Cách đơn giản | Vấn đề |
|---|---|
| Vẽ sơ đồ kiến trúc và dựa vào code review | Sơ đồ không tự kiểm tra được. Vi phạm nhỏ lọt qua review và tích dần cho tới khi ranh giới không còn. |
| Tách mỗi tầng thành một module Maven riêng | Ép được hướng phụ thuộc, nhưng tăng số `pom.xml` và thời gian build. Cách này cũng không diễn đạt được các luật về annotation (`@Transactional`, `@Retryable`), về tên class, hay về trường của một class cụ thể. |
| Thư viện dùng chung giữa ba ứng dụng (DTO, client) | Ba ứng dụng bị buộc phải nâng cấp và triển khai cùng nhau. Dự án chọn cho mỗi ứng dụng tự định nghĩa model wire, và dùng ArchUnit cấm import chéo. |
| Chia package theo tầng kỹ thuật cho cả ứng dụng (`controller/`, `service/`, `repository/`) | Một tính năng bị rải khắp nơi và không nhìn ra ranh giới module. Cách chia này bị một luật cấm hẳn. |
| Dùng workflow engine (Temporal, Camunda) cho Saga | Thêm một hệ thống phải vận hành, và trạng thái nằm ngoài database của ứng dụng. Với luồng ba bước thu phí, chuyển tiền và hoàn phí, worker cộng với bảng trạng thái và `UPDATE` có điều kiện là đủ, và kiểm chứng được bằng integration test. |

## Bằng chứng

Không có demo cho phần này. Bằng chứng là chính các test kiến trúc, chạy bằng `scripts/build/mvn-test.sh <app>` cùng với unit test.

- [`SagaArchitectureTest`](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/architecture/SagaArchitectureTest.java): 44 luật. Gồm ranh giới giữa các module `loanapplication`, `underwriting`, `disbursement`, `idempotency` và `audit`; tầng domain và application; kiểu gRPC sinh ra; các luật về transaction và audit; cấm workflow engine và service làm mọi thứ.
- [`LoanApplicationArchitectureTest` của Saga](../../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/architecture/LoanApplicationArchitectureTest.java): 12 luật cho module hồ sơ vay. Gồm controller không gọi thẳng nơi lưu trữ, ký hợp đồng không mở transaction, cấm `@Retryable`, lệnh ghi không chứa OTP, controller không tự ghi audit.
- [`BffArchitectureTest`](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/architecture/BffArchitectureTest.java) và [`LoanApplicationArchitectureTest` của BFF](../../lending-bff-gateway/src/test/java/com/digitalbank/lending/bff/architecture/LoanApplicationArchitectureTest.java): 18 luật. Gồm các tính năng `dashboard`, `document`, `loanapplication` không phụ thuộc lẫn nhau; tầng application không phụ thuộc HTTP; BFF không truy cập database và không import code của Saga hay Simulator.
- [`SimulatorArchitectureTest`](../../external-systems-simulator/src/test/java/com/digitalbank/lending/simulator/architecture/SimulatorArchitectureTest.java): 19 luật. Gồm 8 hệ thống giả lập độc lập với nhau, framework persistence chỉ nằm trong `platform.persistence`, Simulator không có khái niệm nghiệp vụ cho vay, adapter REST không dùng kiểu gRPC.

**Code chính**
- Module giải ngân theo hexagonal: [`disbursement/`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement)
- Các port gọi ra ngoài: [`disbursement/application/port/out`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/port/out)
- Kiểm tra transaction lúc chạy: [`DisbursementOrchestrationService`](../../lending-saga-orchestrator/src/main/java/com/digitalbank/lending/saga/disbursement/application/service/DisbursementOrchestrationService.java)

## Giới hạn

- **Nhiều luật cho phép "không có gì để kiểm".** 49 luật dùng `allowEmptyShould(true)`, để luật vẫn chạy khi một package chưa có class nào. Nếu đổi tên package, luật vẫn đạt nhưng không còn kiểm tra gì, và không ai được báo.
- **Một số luật dựa vào tên class.** Ví dụ luật về `@Transactional` chỉ áp cho class tên `DisbursementOrchestrationService`. Đổi tên class mà quên sửa luật thì mất bảo vệ.
- **Các module chưa đồng nhất.** `disbursement` và `underwriting` chia theo `domain`, `application`, `adapter`. `loanapplication` dùng cách chia cũ hơn là `api` và `internal`. Adapter lưu trữ của mọi module nằm chung ở `platform.persistence` thay vì trong từng module.
- **ArchUnit chỉ thấy phụ thuộc trong code đã biên dịch.** Nó không bắt được truy cập qua reflection. Nó cũng không kiểm hợp đồng API giữa các ứng dụng: chưa có contract test tự động giữa BFF và Saga. Mỗi bên tự kiểm phía mình bằng MockWebServer.
