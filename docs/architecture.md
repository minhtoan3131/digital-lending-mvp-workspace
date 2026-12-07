# Kiến trúc

Tài liệu này trả lời câu hỏi: **các phần của hệ thống ghép với nhau thế nào?** Nó mô tả các thành phần, dữ liệu nằm ở đâu, các luồng chính và vòng đời của từng loại bản ghi. Những kỹ thuật khó bên trong mỗi luồng (idempotency, tranh chấp, kết quả chưa rõ, bù trừ...) được trình bày riêng ở [docs/highlights](highlights/README.md). Lý do chọn các hướng thiết kế lớn nằm ở [decisions.md](decisions.md).

## Tổng quan

```mermaid
flowchart LR
    App["Ứng dụng di động"]
    KC["Keycloak<br/>realm digital-lending-mvp"]

    subgraph BFF_BOX["lending-bff-gateway :8080"]
        BFF["BFF<br/>(không có database)"]
    end

    subgraph SAGA_BOX["lending-saga-orchestrator :8081"]
        SagaApi["API nội bộ"]
        UW["Worker thẩm định"]
        DW["Worker giải ngân"]
    end

    subgraph SIM_BOX["external-systems-simulator :8082 / gRPC :9092"]
        CRM["CRM"]
        DMS["Kho chứng từ"]
        UWP["AML, CIC, eKYC"]
        RULE["Rule engine"]
        FEE["Dịch vụ phí"]
        CORE["Core Banking"]
    end

    SagaDB[("saga_db")]
    SimDB[("simulator_db")]
    Files[("Volume file chứng từ")]

    App -->|"REST + JWT khách hàng"| BFF
    BFF -->|REST| CRM
    BFF -->|"REST: số dư"| CORE
    BFF -->|"REST: upload stream"| DMS
    BFF -->|REST| SagaApi
    SagaApi --> SagaDB
    UW --> SagaDB
    DW --> SagaDB
    UW -->|REST| UWP
    UW -->|gRPC| RULE
    DW -->|gRPC| FEE
    DW -->|"REST: chuyển tiền, tra trạng thái"| CORE
    SIM_BOX --> SimDB
    DMS --> Files
    KC -. token .-> App
    KC -. token dịch vụ .-> BFF
    KC -. token dịch vụ .-> SAGA_BOX
```

| Thành phần | Vai trò |
|---|---|
| `lending-bff-gateway` | Cửa vào duy nhất của ứng dụng di động. Xác thực khách hàng, kiểm tra request, gộp dữ liệu dashboard, chuyển file chứng từ sang kho chứng từ, chuyển các thao tác hồ sơ vay sang Saga. Không giữ trạng thái nghiệp vụ. |
| `lending-saga-orchestrator` | Nơi duy nhất giữ trạng thái hồ sơ vay. Nhận lệnh từ BFF, ghi lệnh xuống database, rồi để hai worker nền thực hiện các bước cần gọi hệ thống ngoài: thẩm định và giải ngân. |
| `external-systems-simulator` | Đóng vai 8 hệ thống bên ngoài, ghi lại mọi lời gọi nhận được, và bật được lỗi giả lập. Xem [README của Simulator](../external-systems-simulator/README.md). |
| Keycloak | Cấp token cho khách hàng, nhân viên vận hành và các ứng dụng. |
| PostgreSQL | Một instance trên máy local, chứa ba database riêng: `saga_db`, `simulator_db`, `keycloak_db`. |

## Dữ liệu nằm ở đâu

Mỗi ứng dụng có database riêng, và không ứng dụng nào đọc database của ứng dụng khác. Muốn biết thông tin của hệ thống khác thì phải gọi API của hệ thống đó.

| Nơi lưu | Bảng | Nội dung |
|---|---|---|
| `saga_db` | `loan_application` | Hồ sơ vay: chủ hồ sơ, số tiền đề nghị và được duyệt, trạng thái, thông tin ký hợp đồng. |
| | `loan_document_reference` | Mã chứng từ do kho chứng từ cấp. Saga không lưu file. |
| | `idempotency_record` | Idempotency key, hash của request và kết quả để phát lại. |
| | `underwriting_execution` | Tiến trình thẩm định của mỗi hồ sơ: đang ở bước nào, worker nào giữ. |
| | `disbursement_transaction` | Tiến trình giải ngân của mỗi hồ sơ: các mã thao tác, mã tham chiếu của dịch vụ phí và Core, lease. Không có cột số tiền. |
| | `security_audit_event` | Các lần bị từ chối vì lý do bảo mật. |
| `simulator_db` | `simulator_fee_operation`, `simulator_fee_refund`, `simulator_core_transaction` | Kết quả thu phí, hoàn phí, chuyển tiền, lưu theo mã do bên gọi gửi để chặn trùng. |
| | `simulator_dms_object` | Thông tin của file chứng từ đã nhận. |
| | `simulator_call_journal` | Mỗi lời gọi Simulator nhận được là một dòng, không có payload gốc. |
| | `simulator_fault_profile` | Lỗi giả lập đang bật. |
| Volume Docker | | Nội dung file chứng từ. |
| `keycloak_db` | | Người dùng, client, scope của Keycloak. |

Saga lưu **mã tham chiếu** tới dữ liệu của hệ thống khác, không lưu bản sao: mã chứng từ, mã giao dịch phí (`fee_transaction_ref`), mã giao dịch Core (`core_reference_no`), mã hoàn phí (`fee_refund_ref`). Khi cần đối soát, các mã này là chỗ nối giữa hai bên.

## Xác thực giữa các thành phần

```mermaid
sequenceDiagram
    autonumber
    participant App as Ứng dụng di động
    participant KC as Keycloak
    participant BFF
    participant Saga
    participant Sim as Simulator

    App->>KC: Đăng nhập
    KC-->>App: JWT khách hàng (sub, cifCode, scope)
    App->>BFF: Request + JWT khách hàng
    Note over BFF: Kiểm tra chữ ký, issuer, audience,<br/>cifCode và scope của endpoint
    BFF->>KC: client credentials, scope lending.saga.invoke
    KC-->>BFF: Token dịch vụ của BFF
    BFF->>Saga: Request + token dịch vụ<br/>+ X-Customer-Subject, X-Customer-Cif-Code
    Note over Saga: Chỉ chấp nhận token có azp là BFF.<br/>Header danh tính chỉ được tin khi đi cùng token này.
    Saga->>KC: client credentials, scope riêng cho từng hệ thống
    KC-->>Saga: Token dịch vụ của Saga
    Saga->>Sim: Lời gọi + token dịch vụ (ví dụ scope simulator.core.disburse)
```

Token của khách hàng không bao giờ đi quá BFF. Token dịch vụ được lưu tạm và dùng lại cho tới gần lúc hết hạn. Chi tiết ở [Bảo mật và audit](highlights/security-audit.md).

## Các luồng chính

Hành trình vay gồm các thao tác sau. Ba thao tác cần gọi nhiều hệ thống (thẩm định, giải ngân) chạy nền, nên API trả `202 Accepted` ngay và ứng dụng di động hỏi lại trạng thái.

| Thao tác | Đường đi | Kiểu | Mã trả về |
|---|---|---|---|
| Xem dashboard | BFF gọi CRM và Core | Đồng bộ | 200, kể cả khi một bên lỗi |
| Tải chứng từ | BFF chuyển stream sang kho chứng từ | Đồng bộ | 201, kèm mã chứng từ |
| Nộp hồ sơ | BFF gọi Saga. Saga ghi lệnh, worker thẩm định sau. | Bất đồng bộ | 202 |
| Xem hồ sơ | BFF gọi Saga | Đồng bộ | 200 |
| Ký hợp đồng | BFF gọi Saga, Saga kiểm tra OTP và ghi | Đồng bộ | 200 |
| Xác nhận giải ngân | BFF gọi Saga. Saga ghi lệnh, worker giải ngân sau. | Bất đồng bộ | 202 |

### Nộp hồ sơ và thẩm định

```mermaid
sequenceDiagram
    autonumber
    participant App as Ứng dụng di động
    participant BFF
    participant Saga as Saga API
    participant DB as saga_db
    participant W as Worker thẩm định
    participant Sim as Simulator

    App->>BFF: POST /api/v1/documents (file)
    BFF->>Sim: POST /v1/dms/objects (stream)
    Sim-->>BFF: documentId
    BFF-->>App: 201 documentId

    App->>BFF: POST /api/v1/loan-applications<br/>X-Idempotency-Key, documentId
    BFF->>Saga: POST /internal/v1/loan-applications
    Saga->>DB: Một transaction: bản ghi idempotency, hồ sơ PENDING_EVALUATION,<br/>mã chứng từ, tiến trình thẩm định READY, kết quả để phát lại
    Saga-->>BFF: 202
    BFF-->>App: 202 loanApplicationId

    loop Mỗi bước: AML, CIC, eKYC, Rule engine
        W->>DB: Nhận việc (FOR UPDATE SKIP LOCKED, lease)
        W->>Sim: Gọi hệ thống thẩm định của bước này
        Sim-->>W: Kết quả
        W->>DB: Lưu bước đã xong, chuyển sang bước sau<br/>(hoặc kết thúc sớm nếu bị từ chối hay chưa rõ)
    end
    W->>DB: Hồ sơ APPROVED, REJECTED hoặc MANUAL_REVIEW

    App->>BFF: GET /api/v1/loan-applications/{id}
    BFF->>Saga: GET /internal/v1/loan-applications/{id}
    Saga-->>App: Trạng thái hiện tại (qua BFF)
```

Mỗi bước thẩm định được lưu riêng. Worker chết giữa chừng thì worker khác tiếp tục từ bước đang dở, không gọi lại các bước đã xong. Cách phân loại kết quả "không đạt" và "chưa rõ" ở [Kiểm thử bằng lỗi có chủ đích](highlights/fault-injection.md).

### Ký hợp đồng

Đồng bộ trong một request. Saga kiểm tra theo thứ tự: đúng chủ hồ sơ, hồ sơ đang `APPROVED`, OTP đúng. Sau đó Saga ghi chữ ký bằng một câu `UPDATE` có điều kiện. Ký hợp đồng không làm đổi trạng thái hồ sơ, chỉ ghi thêm phiên bản và thời điểm ký. Chi tiết ở [Bảo mật và audit](highlights/security-audit.md).

### Xác nhận giải ngân và giải ngân

```mermaid
sequenceDiagram
    autonumber
    participant App as Ứng dụng di động
    participant BFF
    participant Saga as Saga API
    participant DB as saga_db
    participant W as Worker giải ngân
    participant Fee as Dịch vụ phí (gRPC)
    participant Core as Core Banking (REST)

    App->>BFF: POST .../disbursements, approvedAmount, X-Idempotency-Key
    BFF->>Saga: POST /internal/v1/loan-applications/{id}/disbursements
    Note over Saga: Kiểm tra chủ hồ sơ, đã ký hợp đồng,<br/>số tiền khớp số được duyệt
    Saga->>DB: Một transaction: bản ghi idempotency, giao dịch INIT,<br/>hồ sơ DISBURSING, kết quả để phát lại
    Saga-->>App: 202 (qua BFF)

    W->>DB: Nhận giao dịch INIT
    W->>Fee: CollectFee (fee_operation_id cố định)
    Fee-->>W: Đã thu
    W->>DB: FEE_COLLECTED + mã giao dịch phí
    W->>DB: Lưu core_trace_no, CORE_DISBURSING
    W->>Core: POST /v1/core/transactions (core_trace_no)
    alt Core xác nhận
        Core-->>W: BOOKED + mã giao dịch Core
        W->>DB: Một transaction: giao dịch COMPLETED, hồ sơ DISBURSED
    else Hết thời gian chờ
        W->>DB: CORE_TIMEOUT_UNKNOWN, hẹn giờ hỏi lại
        W->>Core: GET /v1/core/transactions/{core_trace_no}
    else Core từ chối dứt khoát
        W->>DB: FEE_REFUNDING + mã hoàn phí cố định
        W->>Fee: RefundFee
        W->>DB: Một transaction: giao dịch FAILED, hồ sơ DISBURSEMENT_FAILED
    end
```

API xác nhận giải ngân không gọi hệ thống ngoài nào. Nó chỉ ghi lệnh, mọi lời gọi ra ngoài đều do worker thực hiện, ngoài transaction database. Các nhánh của giao dịch được trình bày ở [Không đoán khi không biết](highlights/unknown-outcome.md) và [Saga bù trừ](highlights/saga-compensation.md).

## Vòng đời của các bản ghi

### Hồ sơ vay (`loan_application`)

```mermaid
stateDiagram-v2
    [*] --> PENDING_EVALUATION: nộp hồ sơ
    PENDING_EVALUATION --> APPROVED: mọi bước thẩm định đạt
    PENDING_EVALUATION --> REJECTED: AML hoặc Rule engine từ chối
    PENDING_EVALUATION --> MANUAL_REVIEW: một bước chưa rõ, hoặc Rule engine yêu cầu
    APPROVED --> APPROVED: ký hợp đồng (ghi thêm phiên bản, thời điểm ký)
    APPROVED --> DISBURSING: xác nhận giải ngân (chỉ khi đã ký)
    DISBURSING --> DISBURSED: Core xác nhận chuyển tiền
    DISBURSING --> DISBURSEMENT_FAILED: phí bị từ chối, hoặc Core từ chối và phí đã hoàn
    REJECTED --> [*]
    DISBURSED --> [*]
    DISBURSEMENT_FAILED --> [*]
```

Đây là trạng thái khách hàng nhìn thấy. Trong lúc hồ sơ ở `DISBURSING`, giao dịch giải ngân có thể đi qua nhiều trạng thái kỹ thuật, nhưng khách không thấy các trạng thái đó.

### Tiến trình thẩm định (`underwriting_execution`)

```mermaid
stateDiagram-v2
    [*] --> READY: tạo cùng lúc với hồ sơ, bước AML
    READY --> PROCESSING: worker nhận việc (lease)
    PROCESSING --> READY: lưu bước đã xong, chuyển sang bước sau
    PROCESSING --> PROCESSING: lease hết hạn, worker khác nhận lại
    PROCESSING --> COMPLETED: có kết quả cuối cho hồ sơ
    PROCESSING --> OPERATIONAL_FAILED: lỗi phía mình, hoặc vượt số lần nhận việc
    COMPLETED --> [*]
    OPERATIONAL_FAILED --> [*]
```

Thứ tự các bước là AML, CIC, eKYC, Rule engine. `OPERATIONAL_FAILED` không đổi trạng thái hồ sơ: hồ sơ vẫn ở `PENDING_EVALUATION`.

### Giao dịch giải ngân (`disbursement_transaction`)

```mermaid
stateDiagram-v2
    [*] --> INIT: xác nhận giải ngân
    INIT --> FEE_COLLECTED: thu phí thành công
    INIT --> FAILED: dịch vụ phí từ chối
    FEE_COLLECTED --> CORE_DISBURSING: lưu core_trace_no rồi mới gửi lệnh
    CORE_DISBURSING --> COMPLETED: Core xác nhận
    CORE_DISBURSING --> CORE_TIMEOUT_UNKNOWN: chưa rõ kết quả
    CORE_DISBURSING --> FEE_REFUNDING: Core từ chối dứt khoát
    CORE_TIMEOUT_UNKNOWN --> COMPLETED: hỏi lại, Core xác nhận
    CORE_TIMEOUT_UNKNOWN --> FEE_REFUNDING: hỏi lại, Core từ chối
    FEE_REFUNDING --> FAILED: dịch vụ phí xác nhận đã hoàn
    COMPLETED --> [*]
    FAILED --> [*]
```

Hai trạng thái `CORE_TIMEOUT_UNKNOWN` và `FEE_REFUNDING` có thể được gắn thêm cờ chờ người vận hành (`operator_review_reason`), nếu quá hạn tự xử lý mà kết quả vẫn chưa rõ. Khi bị gắn cờ, trạng thái giữ nguyên, nhưng worker không nhận giao dịch đó nữa.

### Hai vòng đời đi cùng nhau thế nào

| Giao dịch giải ngân | Hồ sơ vay | Ghi chú |
|---|---|---|
| Chưa có | `APPROVED` | Chưa xác nhận giải ngân. |
| `INIT`, `FEE_COLLECTED`, `CORE_DISBURSING`, `CORE_TIMEOUT_UNKNOWN`, `FEE_REFUNDING` | `DISBURSING` | Giao dịch và hồ sơ được tạo, đổi trạng thái trong cùng một transaction. |
| `COMPLETED` | `DISBURSED` | Hai bản ghi đổi trong cùng một transaction. |
| `FAILED` | `DISBURSEMENT_FAILED` | Hai bản ghi đổi trong cùng một transaction. Lỗi giữa chừng thì cả hai rollback. |

Mỗi hồ sơ có tối đa một giao dịch giải ngân, kể cả sau khi thất bại (ràng buộc `UNIQUE`).

## Worker nền

Hai worker của Saga dùng chung một mô hình:

1. Chạy theo chu kỳ (`@Scheduled`, mỗi 500ms trong profile `local`). Hai lượt chạy không chồng lên nhau trong cùng một instance.
2. Mỗi lượt xử lý tối đa 10 việc, nhưng **nhận từng việc ngay trước khi làm**, không nhận cả lô trước, để việc đang xếp hàng không bị hết lease.
3. Nhận việc bằng `FOR UPDATE SKIP LOCKED` và giữ việc bằng lease 15 giây. Nhiều instance của Saga chạy cùng lúc không xử lý trùng.
4. Gọi hệ thống ngoài **sau khi** transaction nhận việc đã commit. Ghi kết quả bằng một câu `UPDATE` có điều kiện về `version`, trạng thái và lease.
5. Khi ứng dụng bắt đầu tắt, worker ngừng nhận việc mới. Việc đang làm được làm nốt; nếu không kịp, worker khác nhận lại sau khi lease hết hạn.

Chi tiết ở [Xử lý tranh chấp](highlights/concurrency-control.md).

## Theo dõi một request qua các ứng dụng

Mỗi request mang header `X-Correlation-ID`. BFF nhận header này từ client hoặc tự tạo, rồi chuyển tiếp sang Saga. Saga chuyển tiếp sang Simulator. Cùng một giá trị xuất hiện ở:

- log của cả ba ứng dụng;
- cột `correlation_id` của `underwriting_execution`, `disbursement_transaction` và `security_audit_event`;
- journal của Simulator.

Nhờ vậy, từ một request của khách có thể lần ra mọi lời gọi hệ thống ngoài mà request đó gây ra, kể cả các lời gọi do worker thực hiện sau đó. Các demo dùng đúng cách này để đối chiếu dữ liệu giữa Saga và Simulator.

## Cấu trúc bên trong mỗi ứng dụng

Mỗi ứng dụng chia theo kiến trúc hexagonal: nghiệp vụ ở giữa, web, database và client gọi ra ngoài là các adapter. Hơn 90 luật ArchUnit kiểm tra các ranh giới này ở mỗi lần build. Xem [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md) và README của từng ứng dụng:

- [lending-bff-gateway](../lending-bff-gateway/README.md)
- [lending-saga-orchestrator](../lending-saga-orchestrator/README.md)
- [external-systems-simulator](../external-systems-simulator/README.md)

## Giới hạn của kiến trúc hiện tại

- **`MANUAL_REVIEW` chưa có bước tiếp theo.** Chưa có API hay màn hình cho nhân viên duyệt tay. Hồ sơ dừng ở trạng thái này.
- **Ứng dụng di động phải tự hỏi lại trạng thái.** Chưa có thông báo đẩy hay webhook khi thẩm định hoặc giải ngân xong.
- **Worker quét database theo chu kỳ**, không có hàng đợi sự kiện. Việc mới chờ tối đa một chu kỳ quét.
- **Chưa có công cụ cho người vận hành** với giao dịch bị gắn cờ, chưa có metric hay tracing phân tán. Việc theo dõi dựa vào log và correlation ID.
- **Chỉ chạy trên máy local** bằng Docker Compose và Maven. Chưa có cấu hình triển khai, và các ứng dụng gọi nhau bằng HTTP thường.
