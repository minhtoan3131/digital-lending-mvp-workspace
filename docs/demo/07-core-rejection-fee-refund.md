# Demo hoàn phí khi Core Banking từ chối chuyển tiền

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng có hồ sơ vay 50.000.000 VND đã được duyệt và đã ký hợp đồng, rồi yêu cầu giải ngân.
- Saga thu phí xong và gửi lệnh chuyển tiền. Core Banking từ chối vì tài khoản nhận đã đóng.


**Xử lý sai thường gặp**

- Bỏ qua bước hoàn phí, khiến khách chịu phí cho lần giải ngân thất bại.
- Hoàn phí lần nữa bằng mã mới khi chưa nhận được phản hồi, khiến cùng khoản phí được hoàn hai lần.
- Coi HTTP 4xx hoặc timeout là từ chối dứt khoát, rồi hoàn phí dù tiền có thể đã chuyển.
- Báo giải ngân thất bại trước khi trả lại phí cho khách.


**Xử lý đúng (kỳ vọng)**

- Saga chỉ coi Core Banking từ chối dứt khoát khi phản hồi thành công có REJECTED, đúng mã lệnh đã gửi và mã từ chối hợp lệ. Khi chưa rõ kết quả, Saga hỏi trạng thái của chính lệnh cũ.
- Saga lưu một mã hoàn phí cho khoản phí đã thu và dùng lại mã đó nếu phải thử lại. Simulator chỉ ghi nhận một lần hoàn cho mỗi khoản phí.
- Saga gọi dịch vụ hoàn phí ngoài transaction của database. Trong lúc chờ xác nhận hoàn phí, hồ sơ vẫn DISBURSING.
- Sau khi phí được hoàn, Saga ghi FAILED cho giao dịch và DISBURSEMENT_FAILED cho hồ sơ trong cùng transaction.

**Tài liệu highlight Saga bù trừ:** [docs/highlights/saga-compensation.md](../../docs/highlights/saga-compensation.md)

**Tài liệu highlight Kiểm thử bằng lỗi có chủ đích:** [docs/highlights/fault-injection.md](../../docs/highlights/fault-injection.md)


**Tổng quan cách làm của script**

1. Chuẩn bị một hồ sơ đã được duyệt và đã ký hợp đồng.
2. Bật CORE_REJECTED trên Simulator để Core Banking từ chối lệnh chuyển tiền mới.
3. Gửi yêu cầu giải ngân đến BFF và chờ khách hàng thấy hồ sơ DISBURSEMENT_FAILED.
4. Đối chiếu mã giao dịch, khoản phí và khoản hoàn giữa hai database. Đếm các lời gọi trong nhật ký của Simulator.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


**1. Script nộp một hồ sơ 50.000.000 VND, chờ hồ sơ được duyệt rồi ký hợp đồng bằng OTP (không in request)**


Hồ sơ đã sẵn sàng giải ngân. Mã hồ sơ (loanApplicationId): d14d99ce-6c45-4c5e-b414-b53daa4fa77f


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ chuẩn bị trong Saga</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.approved_amount, a.contract_signed, a.contract_version, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = 'd14d99ce-6c45-4c5e-b414-b53daa4fa77f'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount | contract_signed | contract_version |               document_id                
--------------------------------------+------------------+-----------------+-----------------+------------------+------------------------------------------
 d14d99ce-6c45-4c5e-b414-b53daa4fa77f |         50000000 |        50000000 | t               | 1.0              | DMS-OBJ-e51edc97d9d0459fb0cd8a6c191b543f
(1 row)
```

- d14d99ce-6c45-4c5e-b414-b53daa4fa77f: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị
- DMS-OBJ-e51edc97d9d0459fb0cd8a6c191b543f: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.
- contract_signed t (true), contract_version 1.0: hợp đồng đã ký.
- document_id: chứng từ thu nhập đã upload được gắn với hồ sơ.

</details>


**2. Script bật lỗi giả lập CORE_REJECTED trên Simulator**


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật trên Simulator</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile |             updated_at             
----------------+------------------------------------
 CORE_REJECTED  | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- CORE_REJECTED: Core Banking lưu kết quả từ chối cho lệnh chuyển tiền mới và trả HTTP 200 với REJECTED và mã ACCOUNT_CLOSED.

</details>


### Thời điểm 1 · Gửi yêu cầu giải ngân qua BFF

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/d14d99ce-6c45-4c5e-b414-b53daa4fa77f/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 76d2fe2f-399e-41db-9677-e4243f74973a

{
  "approvedAmount": 50000000
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "d14d99ce-6c45-4c5e-b414-b53daa4fa77f",
    "disbursementTransactionId": "<UUID do Saga tạo cho giao dịch giải ngân>",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "<thời điểm BFF nhận yêu cầu>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

- d14d99ce-6c45-4c5e-b414-b53daa4fa77f: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị

**Giải thích:**

- 202 Accepted: BFF đã nhận yêu cầu và chuyển sang Saga. Saga xử lý giải ngân ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.
- disbursementTransactionId: mã giao dịch giải ngân trong Saga. Script dùng mã này để tra database ở dưới.
- idempotencyReplayed false: đây là lần gửi đầu tiên của request này, không phải kết quả cũ được trả lại.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "d14d99ce-6c45-4c5e-b414-b53daa4fa77f",
    "disbursementTransactionId": "8ccf7376-eec1-4899-8f0b-6396ee9c0944",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:46:51.103089Z"
  },
  "meta": {
    "correlationId": "d5c58aeb-54c7-49b6-99a8-b1680a0235d5",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


### Thời điểm 2 · Đọc kết quả giải ngân sau khi hoàn phí

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/d14d99ce-6c45-4c5e-b414-b53daa4fa77f
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d14d99ce-6c45-4c5e-b414-b53daa4fa77f",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSEMENT_FAILED",
    "contractSigned": true,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": "8ccf7376-eec1-4899-8f0b-6396ee9c0944"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- d14d99ce-6c45-4c5e-b414-b53daa4fa77f: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị
- 8ccf7376-eec1-4899-8f0b-6396ee9c0944: disbursementTransactionId trong phản hồi xác nhận giải ngân

**Giải thích:**

- applicationStatus DISBURSEMENT_FAILED: khách hàng thấy kết quả giải ngân thất bại sau khi hoàn phí.
- disbursementTransactionId khớp với mã trong phản hồi xác nhận giải ngân.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d14d99ce-6c45-4c5e-b414-b53daa4fa77f",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSEMENT_FAILED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:46:48.532014Z",
    "updatedAt": "2026-12-08T07:46:51.789878Z",
    "disbursementTransactionId": "8ccf7376-eec1-4899-8f0b-6396ee9c0944"
  },
  "meta": {
    "correlationId": "41829cff-b73c-4702-92ac-a3066f522679",
    "timestamp": "2026-12-08T07:46:51.951451Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và giao dịch giải ngân trong Saga</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.application_status, t.execution_status, t.failure_reason, t.fee_operation_id, t.fee_transaction_ref, t.core_trace_no, t.core_rejection_code, t.refund_operation_id, t.fee_refund_ref FROM disbursement_transaction t JOIN loan_application a ON a.id = t.loan_application_id WHERE t.id = '8ccf7376-eec1-4899-8f0b-6396ee9c0944' AND a.id = 'd14d99ce-6c45-4c5e-b414-b53daa4fa77f'"
```

**Kỳ vọng:**

```text
 application_status  | execution_status |       failure_reason       |  fee_operation_id   |  fee_transaction_ref   |      core_trace_no      | core_rejection_code | refund_operation_id  |     fee_refund_ref      
---------------------+------------------+----------------------------+---------------------+------------------------+-------------------------+---------------------+----------------------+-------------------------
 DISBURSEMENT_FAILED | FAILED           | CORE_REJECTED_FEE_REFUNDED | <UUID lệnh thu phí> | <mã giao dịch thu phí> | <UUID lệnh chuyển tiền> | ACCOUNT_CLOSED      | <UUID lệnh hoàn phí> | <mã giao dịch hoàn phí>
(1 row)
```

**Giải thích:**

- Saga lưu DISBURSEMENT_FAILED cho hồ sơ và FAILED cho giao dịch trong cùng transaction sau khi đã có fee_refund_ref.
- core_rejection_code ACCOUNT_CLOSED: Core Banking từ chối vì tài khoản nhận đã đóng.
- fee_operation_id và fee_transaction_ref nhận diện khoản phí đã thu. refund_operation_id nhận diện lệnh hoàn phí, còn fee_refund_ref là mã kết quả do dịch vụ phí cấp.

</details>


### Thời điểm 3 · Đối chiếu dữ liệu từ Core Banking và dịch vụ phí


<details>
<summary><b>Hướng dẫn xác minh: lệnh chuyển tiền bị từ chối trong Core Banking</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, transaction_status, rejection_code, transaction_amount, host_transaction_id, booked_at FROM simulator_core_transaction WHERE client_transaction_ref = '640e6d79-2a64-40b3-a054-f859779bb8b8'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        | transaction_status | rejection_code | transaction_amount | host_transaction_id | booked_at 
--------------------------------------+--------------------+----------------+--------------------+---------------------+-----------
 640e6d79-2a64-40b3-a054-f859779bb8b8 | REJECTED           | ACCOUNT_CLOSED |           50000000 |                     | 
(1 row)
```

- 640e6d79-2a64-40b3-a054-f859779bb8b8: core_trace_no từ giao dịch Saga

**Giải thích:**

- Core Banking lưu đúng một dòng REJECTED với client_transaction_ref khớp core_trace_no của Saga.
- host_transaction_id và booked_at trống vì Core Banking đã từ chối lệnh, nên không có giao dịch hạch toán.

</details>


<details>
<summary><b>Hướng dẫn xác minh: khoản hoàn phí ứng với đúng khoản phí đã thu</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT f.fee_operation_id, f.outcome, f.transaction_reference, r.refund_operation_id, r.refund_reference, (r.refund_amount = f.fee_amount AND r.currency = f.currency) AS same_amount, r.currency FROM simulator_fee_refund r JOIN simulator_fee_operation f ON f.fee_operation_id = r.fee_operation_id WHERE r.fee_operation_id = 'c0a1ca9d-75af-4100-a20e-78dac207a43c' AND r.application_reference = 'd14d99ce-6c45-4c5e-b414-b53daa4fa77f'"
```

**Kỳ vọng:**

```text
           fee_operation_id           |  outcome  |        transaction_reference         |         refund_operation_id          |           refund_reference           | same_amount | currency 
--------------------------------------+-----------+--------------------------------------+--------------------------------------+--------------------------------------+-------------+----------
 c0a1ca9d-75af-4100-a20e-78dac207a43c | COLLECTED | 8deb4361-316b-4e75-a42e-7aa6f821849d | d730776e-5b12-4f0b-9cf8-1ab8c05d0a47 | 9cc026a9-b2ec-4886-83b7-bf8e1e8ac536 | t           | VND
(1 row)
```

- c0a1ca9d-75af-4100-a20e-78dac207a43c: fee_operation_id từ giao dịch Saga
- 8deb4361-316b-4e75-a42e-7aa6f821849d: fee_transaction_ref từ giao dịch Saga
- d730776e-5b12-4f0b-9cf8-1ab8c05d0a47: refund_operation_id từ giao dịch Saga
- 9cc026a9-b2ec-4886-83b7-bf8e1e8ac536: fee_refund_ref từ giao dịch Saga

**Giải thích:**

- Truy vấn theo mã thu phí gốc để kiểm tra chỉ có một dòng hoàn phí cho khoản đó.
- transaction_reference và refund_reference khớp với fee_transaction_ref và fee_refund_ref trong Saga.
- same_amount t (true): số tiền hoàn bằng số tiền đã thu. Hai khoản đều có đơn vị VND.

</details>


<details>
<summary><b>Hướng dẫn xác minh: nhật ký các lời gọi của lần giải ngân</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'd5c58aeb-54c7-49b6-99a8-b1680a0235d5' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id             | result_status |           recorded_at            
-------------+--------------------------------------+---------------+----------------------------------
 FEE_COLLECT | c0a1ca9d-75af-4100-a20e-78dac207a43c | SUCCESS       | <thời điểm thu phí>
 CORE_POST   | 640e6d79-2a64-40b3-a054-f859779bb8b8 | REJECTED      | <thời điểm Core Banking từ chối>
 FEE_REFUND  | d730776e-5b12-4f0b-9cf8-1ab8c05d0a47 | SUCCESS       | <thời điểm hoàn phí>
(3 rows)
```

- c0a1ca9d-75af-4100-a20e-78dac207a43c: fee_operation_id từ giao dịch Saga
- 640e6d79-2a64-40b3-a054-f859779bb8b8: core_trace_no từ giao dịch Saga
- d730776e-5b12-4f0b-9cf8-1ab8c05d0a47: refund_operation_id từ giao dịch Saga

**Giải thích:**

- Simulator ghi nhật ký ở phía nhận lệnh. Cùng correlation_id có đúng ba lời gọi theo thứ tự: thu phí, gửi lệnh chuyển tiền, hoàn phí.
- Chỉ có một CORE_POST và một FEE_REFUND. Mỗi operation_id khớp với mã tương ứng của Saga.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(Core Banking, dịch vụ phí)
    Note over Script,Simulator: Chuẩn bị
    Note over Script,Saga: Hồ sơ 50.000.000 VND đã được duyệt và đã ký hợp đồng
    Script ->> Simulator: Bật CORE_REJECTED
    Note over Script,Simulator: Gửi yêu cầu giải ngân
    Script ->> BFF: Yêu cầu giải ngân
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Note over Script,Simulator: Core Banking từ chối, Saga hoàn phí
    Saga ->> Simulator: Thu phí (fee_operation_id)
    Simulator -->> Saga: Thu phí thành công
    Saga ->> Simulator: Gửi lệnh chuyển tiền (core_trace_no)
    Simulator -->> Saga: HTTP 200, REJECTED, ACCOUNT_CLOSED
    Note over Saga: Lưu FEE_REFUNDING và refund_operation_id, hồ sơ vẫn DISBURSING
    Saga ->> Simulator: Hoàn phí (refund_operation_id)
    Simulator -->> Saga: Hoàn phí thành công, trả refund_reference
    Note over Saga: Ghi giao dịch FAILED và hồ sơ DISBURSEMENT_FAILED trong cùng transaction
    Note over Script,Simulator: Đọc kết quả
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSEMENT_FAILED
    BFF -->> Script: 200, DISBURSEMENT_FAILED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Core Banking từ chối lệnh chuyển tiền vì tài khoản nhận đã đóng.
  - Bằng chứng: Core Banking lưu REJECTED, ACCOUNT_CLOSED và cùng mã lệnh với Saga.
- Saga gửi lệnh chuyển tiền một lần và hoàn đúng số phí đã thu một lần.
  - Bằng chứng: nhật ký có đúng một FEE_COLLECT, một CORE_POST và một FEE_REFUND. Bản ghi hoàn phí khớp mã và số tiền của khoản đã thu.
- Giao dịch kết thúc là FAILED với lý do CORE_REJECTED_FEE_REFUNDED. Khách hàng đọc được DISBURSEMENT_FAILED qua BFF.
  - Bằng chứng: hồ sơ và giao dịch trong Saga có trạng thái kết thúc, kèm mã hoàn phí khớp với Simulator.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.


## Ngoài phạm vi của kịch bản demo này


**Các tình huống và nội dung không được trình diễn**

- Nếu hoàn phí chưa được xác nhận và còn trong thời hạn tự xử lý, Saga thử lại với cùng mã hoàn phí. Quá hạn hoặc dịch vụ phí từ chối chính yêu cầu hoàn phí thì Saga gắn cờ chờ người vận hành, giữ giao dịch ở FEE_REFUNDING và hồ sơ ở DISBURSING.
- Nếu kết quả chuyển tiền vẫn chưa rõ sau thời hạn đối soát, Saga gắn cờ CORE_OUTCOME_UNRESOLVED. Giao dịch giữ CORE_TIMEOUT_UNKNOWN, hồ sơ vẫn DISBURSING và worker dừng xử lý tự động giao dịch đó.
- Gửi thông báo riêng cho khách hàng. Khách hàng xem trạng thái qua API hồ sơ hiện có của BFF.
- Mở rộng API của BFF. Demo sử dụng các trường hiện có, gồm applicationStatus và disbursementTransactionId.
- Dùng Redis, bảng outbox riêng hoặc hệ thống trung chuyển thông điệp (message broker).

**Cách xử lý khi hoàn phí chưa được xác nhận:** [docs/highlights/saga-compensation.md](../../docs/highlights/saga-compensation.md)

**Cách xử lý khi quá hạn đối soát Core Banking:** [docs/highlights/unknown-outcome.md](../../docs/highlights/unknown-outcome.md)

