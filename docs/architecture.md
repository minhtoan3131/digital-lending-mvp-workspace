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
    Files[("Thư mục file chứng từ<br/>(trên máy local)")]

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
| Keycloak | Cấp token cho khách hàng và cho từng ứng dụng. Loại token cho nhân viên vận hành đã được cấu hình và Saga đã kiểm tra được, nhưng chưa có API nghiệp vụ nào cho vận hành dùng. |
| PostgreSQL | Một instance trên máy local, chứa ba database riêng: `saga_db`, `simulator_db`, `keycloak_db`. |

## Môi trường chạy

Hạ tầng chạy trong Docker. Ba ứng dụng chạy trực tiếp trên máy bằng JVM, để dễ debug và xem log.

| Thành phần | Chạy bằng | Cổng trên máy | Khởi động bằng |
|---|---|---|---|
| PostgreSQL 16 | Docker Compose ([`compose.yaml`](../compose.yaml)) | 5432 | `scripts/local/start-infra.sh` |
| Keycloak 26 | Docker Compose | 8446 | `scripts/local/start-infra.sh` |
| `lending-bff-gateway` | JVM, Java 21, profile `local` | 8080 | `scripts/local/start-apps.sh` |
| `lending-saga-orchestrator` | JVM, Java 21, profile `local` | 8081 | `scripts/local/start-apps.sh` |
| `external-systems-simulator` | JVM, Java 21, profile `local` | 8082 (REST), 9092 (gRPC) | `scripts/local/start-apps.sh` |

Cổng của Docker chỉ mở trên `127.0.0.1`. Hướng dẫn chạy đầy đủ ở [scripts/local](../scripts/local/README.md).

## Dữ liệu nằm ở đâu

Mỗi ứng dụng có database riêng, và không ứng dụng nào đọc database của ứng dụng khác. Muốn biết thông tin của hệ thống khác thì phải gọi API của hệ thống đó.

Ranh giới này được database cưỡng chế, không chỉ là quy ước. Script khởi tạo ([`001-create-local-databases.sh`](../infrastructure/postgres/001-create-local-databases.sh)) tạo cho mỗi database một user sở hữu riêng và thu quyền kết nối của mọi user khác (`REVOKE CONNECT ... FROM PUBLIC`). Saga không thể kết nối vào `simulator_db`, kể cả khi code muốn. BFF không có database nào.

Bảng dưới chỉ liệt kê các bảng nghiệp vụ. Ba bảng kỹ thuật được bỏ qua: `persistence_probe`, `simulator_persistence_probe` (kiểm tra kết nối lúc khởi động) và `simulator_seed_record` (ghi lại dữ liệu mẫu nào đã được nạp).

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
| Thư mục trên máy (`SIMULATOR_DMS_STORAGE_ROOT`, mặc định `.local/dms-binary`) | | Nội dung file chứng từ. Simulator chạy trực tiếp trên máy nên ghi file ra thư mục, không dùng volume Docker. |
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
    alt Dashboard, tải chứng từ
        BFF->>KC: client credentials, scope simulator.crm.read,<br/>simulator.core.balance.read, simulator.dms.write
        KC-->>BFF: Token dịch vụ của BFF cho Simulator
        BFF->>Sim: Lời gọi + token dịch vụ
    else Thao tác trên hồ sơ vay
        BFF->>KC: client credentials, scope lending.saga.invoke
        KC-->>BFF: Token dịch vụ của BFF cho Saga
        BFF->>Saga: Request + token dịch vụ<br/>+ X-Customer-Subject, X-Customer-Cif-Code
        Note over Saga: Chỉ chấp nhận token có azp là BFF.<br/>Header danh tính chỉ được tin khi đi cùng token này.
        Saga->>KC: client credentials, scope riêng cho từng hệ thống
        KC-->>Saga: Token dịch vụ của Saga
        Saga->>Sim: Lời gọi + token dịch vụ (ví dụ scope simulator.core.disburse)
    end
    Note over Sim: Mỗi endpoint đòi đúng một scope.<br/>Upload chứng từ chỉ nhận token của BFF,<br/>AML, CIC, eKYC và gRPC chỉ nhận token của Saga.
```

Token của khách hàng không bao giờ đi quá BFF. Mỗi lời gọi giữa các ứng dụng dùng token dịch vụ riêng, chỉ mang các scope cần cho lời gọi đó. Keycloak chỉ cấp cho mỗi client đúng các scope của nó, nên một ứng dụng không thể gọi thao tác vốn dành cho ứng dụng khác: BFF không tự gọi Core để chuyển tiền được, và Saga cũng không upload chứng từ được. Token dịch vụ được lưu tạm và dùng lại cho tới gần lúc hết hạn. Chi tiết ở [Bảo mật và audit](highlights/security-audit.md).

## Các luồng chính

Hành trình vay gồm các thao tác sau. Hai thao tác dẫn tới việc gọi nhiều hệ thống (nộp hồ sơ kéo theo thẩm định, xác nhận giải ngân kéo theo giải ngân) chạy nền, nên API trả `202 Accepted` ngay và ứng dụng di động hỏi lại trạng thái.

| Thao tác | Đường đi | Kiểu | Mã trả về |
|---|---|---|---|
| Xem dashboard | BFF gọi CRM và Core | Đồng bộ | 200, kể cả khi một bên lỗi |
| Tải chứng từ | BFF chuyển stream sang kho chứng từ | Đồng bộ | 201, kèm mã chứng từ |
| Nộp hồ sơ | BFF gọi Saga. Saga ghi lệnh, worker thẩm định sau. | Bất đồng bộ | 202 |
| Xem hồ sơ | BFF gọi Saga | Đồng bộ | 200 |
| Ký hợp đồng | BFF gọi Saga, Saga kiểm tra OTP và ghi | Đồng bộ | 200 |
| Xác nhận giải ngân | BFF gọi Saga. Saga ghi lệnh, worker giải ngân sau. | Bất đồng bộ | 202 |

### Xem dashboard

Đây là luồng duy nhất mà BFF tự gộp dữ liệu từ nhiều hệ thống, không qua Saga.

```mermaid
sequenceDiagram
    autonumber
    participant App as Ứng dụng di động
    participant BFF
    participant CRM as CRM (Simulator)
    participant Core as Core Banking (Simulator)

    App->>BFF: GET /api/v1/dashboard + JWT khách hàng
    Note over BFF: Lấy cifCode và primaryAccountRef<br/>từ JWT, không lấy từ request
    BFF->>CRM: GET /simulator/v1/crm/customer-records/{cifCode}
    alt CRM trả lời
        CRM-->>BFF: Tên khách hàng
    else Lỗi hoặc quá 2 giây
        Note over BFF: Lời chào chung "Dear customer",<br/>đánh dấu FALLBACK
    end
    BFF->>Core: GET /simulator/v1/core/accounts/{primaryAccountRef}/balances
    alt Core trả lời hợp lệ
        Core-->>BFF: Số dư
    else Lỗi, quá 2 giây hoặc dữ liệu sai
        Note over BFF: Số dư null, balanceStatus = UNAVAILABLE.<br/>Không bao giờ hiển thị 0.
    end
    BFF-->>App: 200 kèm trạng thái của từng phần
```

Hai lời gọi chạy lần lượt, mỗi lời gọi có timeout 2 giây. Bên nào lỗi thì chỉ phần đó dùng giá trị thay thế. Riêng lỗi không lấy được token dịch vụ của BFF thì không được thay thế mà trả lỗi, vì đó là lỗi cấu hình phía BFF, không phải lỗi của CRM hay Core. Chi tiết ở [Kiểm thử bằng lỗi có chủ đích](highlights/fault-injection.md).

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
    BFF->>Sim: POST /simulator/v1/dms/objects (stream)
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

Đồng bộ trong một request. Saga kiểm tra theo thứ tự:

1. Đúng chủ hồ sơ. Sai thì trả `404` như hồ sơ không tồn tại, để không lộ hồ sơ của người khác, và ghi audit.
2. Hồ sơ đã ký chưa. Nếu đã ký với cùng `contractVersion` thì trả lại kết quả cũ, không ký lần hai. Nếu đã ký với phiên bản khác thì trả `409` và ghi audit `CONTRACT_VERSION_CONFLICT`.
3. Hồ sơ đang `APPROVED`.
4. OTP đúng.

Sau đó Saga ghi chữ ký bằng một câu `UPDATE` có điều kiện (chưa ký, đang `APPROVED`, đúng `version`). Hai request ký cùng lúc thì chỉ một request ghi được. Request còn lại đọc lại hồ sơ rồi xử lý như bước 2. Ký hợp đồng không làm đổi trạng thái hồ sơ, chỉ ghi thêm phiên bản và thời điểm ký. Chi tiết ở [Bảo mật và audit](highlights/security-audit.md).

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
    Note over Saga: Kiểm tra chủ hồ sơ, hồ sơ APPROVED, đã ký hợp đồng,<br/>số tiền khớp số được duyệt
    Saga->>DB: Một transaction: bản ghi idempotency, giao dịch INIT,<br/>hồ sơ DISBURSING, kết quả để phát lại
    Saga-->>App: 202 (qua BFF)

    Note over W,Core: Mỗi bước dưới đây là một lần worker nhận việc riêng
    W->>DB: Nhận giao dịch INIT
    W->>Fee: CollectFee (fee_operation_id cố định)
    Fee-->>W: Đã thu
    W->>DB: FEE_COLLECTED + mã giao dịch phí
    W->>DB: Nhận giao dịch FEE_COLLECTED.<br/>Commit core_trace_no và CORE_DISBURSING trước khi gửi
    W->>Core: POST /simulator/v1/core/transactions (core_trace_no)
    alt Core xác nhận
        Core-->>W: BOOKED + mã giao dịch Core
        W->>DB: Một transaction: giao dịch COMPLETED, hồ sơ DISBURSED
    else Hết thời gian chờ, mất kết nối
        W->>DB: CORE_TIMEOUT_UNKNOWN, hẹn giờ hỏi lại
        Note over W,Core: Lượt sau, khi tới giờ hẹn
        W->>Core: GET /simulator/v1/core/transactions/{core_trace_no}
        Note over W,Core: Có kết quả thì đi tiếp như hai nhánh còn lại.<br/>Vẫn chưa rõ thì hẹn lần sau, không gửi lại lệnh chuyển tiền.
    else Core từ chối dứt khoát
        W->>DB: FEE_REFUNDING + mã hoàn phí cố định
        Note over W,Fee: Lượt sau
        W->>Fee: RefundFee (refund_operation_id cố định)
        W->>DB: Một transaction: giao dịch FAILED, hồ sơ DISBURSEMENT_FAILED
    end
```

API xác nhận giải ngân không gọi hệ thống ngoài nào. Nó chỉ ghi lệnh, mọi lời gọi ra ngoài đều do worker thực hiện, ngoài transaction database.

Mỗi bước ghi kết quả xuống database trước khi sang bước sau, nên worker chết ở đâu thì worker khác cũng tiếp tục đúng chỗ đó mà không làm lại việc đã xong:

- Chết khi đang thu phí: giao dịch vẫn `INIT`. Lần sau gọi lại với cùng `fee_operation_id`, nên dịch vụ phí trả kết quả cũ, không thu hai lần.
- Chết sau khi đã gửi lệnh cho Core: giao dịch đang `CORE_DISBURSING`. Worker nhận lại sẽ **hỏi trạng thái theo `core_trace_no` chứ không gửi lại lệnh**, vì không biết tiền đã chuyển hay chưa.
- Chết khi đang hoàn phí: giao dịch vẫn `FEE_REFUNDING`. Lần sau gọi lại với cùng `refund_operation_id`, nên không hoàn hai lần.

Các nhánh của giao dịch được trình bày ở [Không đoán khi không biết](highlights/unknown-outcome.md) và [Saga bù trừ](highlights/saga-compensation.md).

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

`MANUAL_REVIEW` hiện là điểm dừng: chưa có API hay màn hình để nhân viên duyệt tay và đưa hồ sơ sang `APPROVED` hoặc `REJECTED`.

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
    INIT --> INIT: chưa rõ đã thu phí chưa,<br/>thử lại cùng fee_operation_id
    INIT --> FEE_COLLECTED: thu phí thành công
    INIT --> FAILED: dịch vụ phí từ chối
    FEE_COLLECTED --> CORE_DISBURSING: lưu core_trace_no rồi mới gửi lệnh
    CORE_DISBURSING --> COMPLETED: Core xác nhận
    CORE_DISBURSING --> CORE_TIMEOUT_UNKNOWN: chưa rõ kết quả
    CORE_DISBURSING --> FEE_REFUNDING: Core từ chối dứt khoát
    CORE_TIMEOUT_UNKNOWN --> CORE_TIMEOUT_UNKNOWN: hỏi lại, vẫn chưa rõ
    CORE_TIMEOUT_UNKNOWN --> COMPLETED: hỏi lại, Core xác nhận
    CORE_TIMEOUT_UNKNOWN --> FEE_REFUNDING: hỏi lại, Core từ chối
    FEE_REFUNDING --> FEE_REFUNDING: chưa rõ đã hoàn chưa,<br/>thử lại cùng refund_operation_id
    FEE_REFUNDING --> FAILED: dịch vụ phí xác nhận đã hoàn
    COMPLETED --> [*]
    FAILED --> [*]
```

Các vòng tự quay lại là chỗ hệ thống **không đoán khi không biết**: khi chưa rõ kết quả, giao dịch giữ nguyên trạng thái và thử lại bằng đúng mã thao tác cũ, chứ không coi là thất bại để làm lại từ đầu.

Hai trạng thái `CORE_TIMEOUT_UNKNOWN` và `FEE_REFUNDING` có thể được gắn thêm cờ chờ người vận hành (`operator_review_reason`):

| Lý do | Trạng thái | Khi nào |
|---|---|---|
| `CORE_OUTCOME_UNRESOLVED` | `CORE_TIMEOUT_UNKNOWN` | Đã quá hạn tự xử lý mà hỏi lại Core vẫn chưa rõ kết quả. Hạn tính từ lúc tạo giao dịch, 30 phút trong profile `local`. |
| `FEE_REFUND_UNCONFIRMED` | `FEE_REFUNDING` | Quá hạn tự xử lý mà vẫn chưa rõ đã hoàn phí chưa. |
| `FEE_REFUND_REQUEST_REJECTED` | `FEE_REFUNDING` | Dịch vụ phí từ chối yêu cầu hoàn phí. Gắn cờ **ngay**, vì thử lại cũng không đổi kết quả. |

Khi bị gắn cờ, trạng thái giữ nguyên để vẫn thấy việc dừng ở bước nào, nhưng worker không nhận giao dịch đó nữa. Hạn chỉ chặn việc thử lại khi vẫn chưa rõ: nếu lần gọi sau hạn nhận được kết quả rõ ràng thì kết quả đó vẫn được lưu bình thường.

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

Thông số chính ở profile `local` (đổi được bằng biến môi trường, xem `application-local.yml` của từng ứng dụng):

| Thông số | Giá trị | Áp dụng cho |
|---|---|---|
| Chu kỳ quét | 500ms | Cả hai worker |
| Số việc tối đa mỗi lượt | 10 | Cả hai worker |
| Lease | 15 giây, khoảng an toàn 1 giây | Cả hai worker |
| Số lần nhận việc tối đa | 3, quá thì `OPERATIONAL_FAILED` | Worker thẩm định |
| Hẹn hỏi lại Core khi chưa rõ | 5 giây | Worker giải ngân |
| Hạn tự xử lý trước khi chờ người vận hành | 30 phút, tính từ lúc tạo giao dịch | Worker giải ngân |
| Timeout lời gọi REST từ Saga ra Simulator | 500ms kết nối, 2 giây chờ phản hồi | Cả hai worker |
| Timeout lời gọi từ BFF | 2 giây với dashboard và đọc hồ sơ; 5 giây chờ phản hồi với lệnh ghi sang Saga | BFF |

Chi tiết ở [Xử lý tranh chấp](highlights/concurrency-control.md).

## Theo dõi một request qua các ứng dụng

Mỗi request mang header `X-Correlation-ID`. BFF nhận header này từ client hoặc tự tạo, rồi chuyển tiếp sang Saga và Simulator. Saga lưu giá trị này vào tiến trình thẩm định và giao dịch giải ngân, nên các worker chạy nền về sau vẫn gửi đúng giá trị đó sang Simulator: qua header với lời gọi REST, qua metadata `x-correlation-id` với lời gọi gRPC. Cùng một giá trị xuất hiện ở:

- log của cả ba ứng dụng;
- cột `correlation_id` của `underwriting_execution`, `disbursement_transaction` và `security_audit_event`;
- journal của Simulator.

Nhờ vậy, từ một request của khách có thể lần ra mọi lời gọi hệ thống ngoài mà request đó gây ra, kể cả các lời gọi do worker thực hiện sau đó. Các demo dùng đúng cách này để đối chiếu dữ liệu giữa Saga và Simulator.

## Cấu trúc bên trong mỗi ứng dụng

BFF và Saga chia theo kiến trúc hexagonal: nghiệp vụ ở giữa, web, database và client gọi ra ngoài là các adapter. Simulator không có nghiệp vụ riêng nên chia theo từng hệ thống giả lập; các hệ thống không phụ thuộc nhau và chỉ `platform.persistence` được dùng framework persistence. Hơn 90 luật ArchUnit kiểm tra các ranh giới này ở mỗi lần build.

Saga là ứng dụng có nhiều nghiệp vụ nhất, nên được chia thành các module theo nghiệp vụ, không theo tầng kỹ thuật:

| Module | Trách nhiệm | Dùng module nào |
|---|---|---|
| `loanapplication` | Hồ sơ vay: nộp, đọc, ký hợp đồng, các bước chuyển trạng thái của hồ sơ | `underwriting` (tạo tiến trình thẩm định cùng transaction nộp hồ sơ), `idempotency`, `audit` |
| `underwriting` | Tiến trình thẩm định, worker thẩm định, gọi AML, CIC, eKYC, Rule engine | `loanapplication.api` (ghi quyết định thẩm định vào hồ sơ) |
| `disbursement` | Xác nhận giải ngân, giao dịch giải ngân, worker giải ngân, gọi dịch vụ phí và Core | `loanapplication.api`, `idempotency`, `audit` |
| `idempotency` | Bản ghi chống gửi trùng và kết quả để phát lại | Không module nghiệp vụ nào |
| `audit` | Ghi sự kiện bảo mật trong transaction riêng | Không module nghiệp vụ nào |
| `foundation`, `platform` | Phần kỹ thuật dùng chung: định danh, thời gian, correlation ID, bảo mật, xử lý lỗi, adapter lưu trữ | |

Phụ thuộc giữa các module nghiệp vụ đi qua package `api` hoặc port, không dùng phần cài đặt bên trong của module khác. `loanapplication` không phụ thuộc `disbursement`, nên giải ngân có thể thay đổi mà không chạm tới hồ sơ vay. Riêng `loanapplication` và `underwriting` phụ thuộc lẫn nhau: nộp hồ sơ phải tạo tiến trình thẩm định trong cùng transaction, còn thẩm định phải ghi quyết định ngược lại vào hồ sơ.

Xem [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md) và README của từng ứng dụng:

- [lending-bff-gateway](../lending-bff-gateway/README.md)
- [lending-saga-orchestrator](../lending-saga-orchestrator/README.md)
- [external-systems-simulator](../external-systems-simulator/README.md)

## Giới hạn của kiến trúc hiện tại

- **`MANUAL_REVIEW` chưa có bước tiếp theo.** Chưa có API hay màn hình cho nhân viên duyệt tay. Hồ sơ dừng ở trạng thái này.
- **Ứng dụng di động phải tự hỏi lại trạng thái.** Chưa có thông báo đẩy hay webhook khi thẩm định hoặc giải ngân xong.
- **Worker quét database theo chu kỳ**, không có hàng đợi sự kiện. Việc mới chờ tối đa một chu kỳ quét. Lý do chọn cách này ở [quyết định 12](decisions.md#12-worker-nhận-việc-thẳng-từ-postgresql).
- **Chưa có công cụ cho người vận hành** với giao dịch bị gắn cờ, chưa có metric hay tracing phân tán. Việc theo dõi dựa vào log và correlation ID.
- **Chỉ chạy trên máy local** bằng Docker Compose và Maven. Chưa có cấu hình triển khai, và các ứng dụng gọi nhau bằng HTTP thường.
