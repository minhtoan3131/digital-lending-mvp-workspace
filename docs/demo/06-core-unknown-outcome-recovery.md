# Demo hệ thống xử lý khi Core Banking trả lời quá chậm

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
- Saga thu phí, rồi gửi lệnh chuyển tiền sang Core Banking và chỉ chờ Core Banking trả lời 2 giây.
- Core Banking thực hiện ngay nhưng 5 giây sau mới trả lời Saga. Hết 2 giây, Saga không biết Core Banking đã thực hiện hay chưa.


**Xử lý sai thường gặp**

- Coi hết giờ chờ là thất bại và báo khách hàng giải ngân không thành công.
  - Thực tế tiền đã chuyển: hồ sơ ghi thất bại trong khi khách hàng đã nhận tiền.
- Tự động gửi lại lệnh chuyển tiền (retry) cho chắc.
  - Lệnh đầu đã thành công, nên khách hàng nhận tiền hai lần.
- Gửi lại lệnh với mã tham chiếu mới.
  - Core Banking không nhận ra đây là lệnh cũ, nên vẫn chuyển tiền lần hai.


**Xử lý đúng (kỳ vọng)**

- Saga ghi "chưa rõ kết quả" (CORE_TIMEOUT_UNKNOWN), không ghi thất bại. Khách hàng vẫn thấy "đang giải ngân".
- Saga không gửi lại lệnh chuyển tiền, mà hỏi Core Banking trạng thái của chính lệnh đã gửi, bằng mã tham chiếu cũ.
- Khi Core Banking xác nhận đã chuyển, Saga ghi hoàn tất cùng mã giao dịch Core Banking cấp.
- Phía Core Banking chỉ có đúng một giao dịch cho lần giải ngân này.

**Tài liệu highlight Không đoán khi không biết:** [docs/highlights/unknown-outcome.md](../../docs/highlights/unknown-outcome.md)

**Tài liệu highlight Kiểm thử bằng lỗi có chủ đích:** [docs/highlights/fault-injection.md](../../docs/highlights/fault-injection.md)


**Tổng quan cách làm của script**

1. Chuẩn bị một hồ sơ đã được duyệt và đã ký hợp đồng.
2. Bật lỗi giả lập CORE_UNKNOWN_OUTCOME trên Simulator. Từ lúc này, Core Banking chuyển tiền ngay khi nhận lệnh nhưng 5 giây sau mới trả lời.
3. Thời điểm 1: gửi yêu cầu giải ngân tới BFF. Ngay khi Saga hết 2 giây chờ, đọc database của Saga và của Simulator.
   - Hai bên lệch nhau: Saga chưa biết kết quả, còn Core Banking đã chuyển tiền.
4. Thời điểm 2: chờ tới khi hồ sơ được giải ngân, rồi đọc nhật ký của Simulator và đối chiếu lại hai database.
   - Nhật ký cho thấy lệnh chuyển tiền chỉ được gửi một lần; mã giao dịch Saga lưu khớp với Core Banking.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


**1. Script nộp một hồ sơ 50.000.000 VND, chờ hồ sơ được duyệt rồi ký hợp đồng bằng OTP (không in request)**


Hồ sơ đã sẵn sàng giải ngân. Mã hồ sơ (loanApplicationId): ac847de0-700e-48c6-9660-9098cf5e92f8


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ chuẩn bị trong Saga</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.approved_amount, a.contract_signed, a.contract_version, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = 'ac847de0-700e-48c6-9660-9098cf5e92f8'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount | contract_signed | contract_version |               document_id                
--------------------------------------+------------------+-----------------+-----------------+------------------+------------------------------------------
 ac847de0-700e-48c6-9660-9098cf5e92f8 |         50000000 |        50000000 | t               | 1.0              | DMS-OBJ-63e3d1ada4bd4fdc88aeeb2e73d171c3
(1 row)
```

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị
- DMS-OBJ-63e3d1ada4bd4fdc88aeeb2e73d171c3: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.
- contract_signed t (true), contract_version 1.0: hợp đồng đã ký.
- document_id: chứng từ thu nhập đã upload được gắn với hồ sơ.

</details>


**2. Script bật lỗi giả lập CORE_UNKNOWN_OUTCOME trên Simulator**


Lúc này Simulator ở trạng thái: Core Banking chuyển tiền ngay khi nhận lệnh, nhưng 5 giây sau mới trả lời.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật trên Simulator</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
    active_profile    |             updated_at             
----------------------+------------------------------------
 CORE_UNKNOWN_OUTCOME | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh.
- CORE_UNKNOWN_OUTCOME: lệnh chuyển tiền được Core Banking thực hiện ngay, nhưng câu trả lời bị giữ 5 giây.

</details>


### Thời điểm 1 · Core Banking chuyển tiền nhưng trả lời quá muộn

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/ac847de0-700e-48c6-9660-9098cf5e92f8/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 9a3b209b-6084-44ba-bed4-8af973ef6552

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
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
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

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị

**Giải thích:**

- 202 Accepted: BFF đã nhận yêu cầu và chuyển sang Saga. Saga thu phí và chuyển tiền ở nền, nên BFF trả lời ngay, không chờ Core Banking.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.
- disbursementTransactionId: mã giao dịch giải ngân trong Saga. Script dùng mã này để tra database ở dưới.
- idempotencyReplayed false: đây là lần gửi đầu tiên của request này, không phải kết quả cũ được trả lại.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
    "disbursementTransactionId": "19fb5b9c-f05c-47cd-8e42-b4e3f5692a74",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:46:35.837717Z"
  },
  "meta": {
    "correlationId": "63f6c6ed-eecf-4b0c-aa96-cdac9f17dcdb",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


Script chờ worker của Saga gửi lệnh chuyển tiền và hết 2 giây chờ Core Banking. Trong lúc chờ, script đọc trạng thái giao dịch trong database của Saga mỗi 0,5 giây.


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân trong Saga, ngay sau khi hết giờ chờ</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, core_trace_no, core_reference_no, updated_at, next_attempt_at FROM disbursement_transaction WHERE id = '19fb5b9c-f05c-47cd-8e42-b4e3f5692a74'"
```

**Kỳ vọng:**

```text
   execution_status   |         core_trace_no         | core_reference_no |       updated_at        |          next_attempt_at          
----------------------+-------------------------------+-------------------+-------------------------+-----------------------------------
 CORE_TIMEOUT_UNKNOWN | <UUID mã tham chiếu Saga tạo> |                   | <thời điểm hết giờ chờ> | <thời điểm 5 giây sau updated_at>
(1 row)
```

**Giải thích:**

- execution_status CORE_TIMEOUT_UNKNOWN: Saga đã gửi lệnh chuyển tiền nhưng hết 2 giây không có câu trả lời, nên ghi "chưa rõ kết quả", không ghi thất bại (FAILED).
- core_trace_no: mã tham chiếu Saga tự tạo và gửi kèm lệnh chuyển tiền. Saga sẽ dùng lại đúng mã này để hỏi Core Banking.
- core_reference_no trống: đây là mã giao dịch Core Banking cấp khi trả lời. Saga chưa nhận được câu trả lời nên chưa có.
- next_attempt_at: lúc worker xử lý tiếp giao dịch này.

</details>


Script đọc hồ sơ qua BFF, như khách hàng mở ứng dụng lúc này.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/ac847de0-700e-48c6-9660-9098cf5e92f8
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSING",
    "contractSigned": true,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": "19fb5b9c-f05c-47cd-8e42-b4e3f5692a74"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị
- 19fb5b9c-f05c-47cd-8e42-b4e3f5692a74: disbursementTransactionId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- applicationStatus DISBURSING: Saga chưa biết kết quả, nên khách hàng vẫn thấy hồ sơ đang giải ngân, không thấy báo thất bại.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSING",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:46:32.886874Z",
    "updatedAt": "2026-12-08T07:46:35.837717Z",
    "disbursementTransactionId": "19fb5b9c-f05c-47cd-8e42-b4e3f5692a74"
  },
  "meta": {
    "correlationId": "cba9a137-134a-46ae-b8e3-b9899a4630b9",
    "timestamp": "2026-12-08T07:46:38.944275Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'ac847de0-700e-48c6-9660-9098cf5e92f8'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 ac847de0-700e-48c6-9660-9098cf5e92f8 | DISBURSING         | <thời điểm cập nhật hồ sơ>
(1 row)
```

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị

**Giải thích:**

- application_status DISBURSING: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch phía Core Banking có mã tham chiếu Saga đã gửi</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount, booked_at FROM simulator_core_transaction WHERE client_transaction_ref = '7dc9c74a-755c-42a5-ae2a-b3bd911e1282'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |       host_transaction_id       | transaction_status | transaction_amount |          booked_at           
--------------------------------------+---------------------------------+--------------------+--------------------+------------------------------
 7dc9c74a-755c-42a5-ae2a-b3bd911e1282 | <mã giao dịch Core Banking cấp> | BOOKED             |           50000000 | <thời điểm chuyển tiền xong>
(1 row)
```

- 7dc9c74a-755c-42a5-ae2a-b3bd911e1282: core_trace_no của giao dịch trong Saga ở Thời điểm 1

**Giải thích:**

- client_transaction_ref là mã tham chiếu Saga gửi kèm lệnh (core_trace_no ở trên). Có dòng này nghĩa là Core Banking đã nhận lệnh.
- transaction_status BOOKED: Core Banking đã chuyển tiền. Đây chính là điều Saga chưa biết.
- host_transaction_id: mã giao dịch Core Banking cấp. Saga chỉ có mã này khi hỏi lại thành công.
- booked_at sớm hơn updated_at của giao dịch trong Saga ở trên: tiền đã chuyển trước khi Saga hết giờ chờ.

</details>


### Thời điểm 2 · Saga hỏi lại trạng thái, không gửi lại lệnh chuyển tiền

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/ac847de0-700e-48c6-9660-9098cf5e92f8
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": "19fb5b9c-f05c-47cd-8e42-b4e3f5692a74"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị
- 19fb5b9c-f05c-47cd-8e42-b4e3f5692a74: disbursementTransactionId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- applicationStatus DISBURSED: hồ sơ chỉ chuyển sang đã giải ngân khi Saga ghi giao dịch giải ngân là COMPLETED.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ac847de0-700e-48c6-9660-9098cf5e92f8",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:46:32.886874Z",
    "updatedAt": "2026-12-08T07:46:43.462377Z",
    "disbursementTransactionId": "19fb5b9c-f05c-47cd-8e42-b4e3f5692a74"
  },
  "meta": {
    "correlationId": "8f4e473b-1585-49d6-b45b-43bc7c8adc57",
    "timestamp": "2026-12-08T07:46:44.028949Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'ac847de0-700e-48c6-9660-9098cf5e92f8'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 ac847de0-700e-48c6-9660-9098cf5e92f8 | DISBURSED          | <thời điểm cập nhật hồ sơ>
(1 row)
```

- ac847de0-700e-48c6-9660-9098cf5e92f8: loanApplicationId của hồ sơ tạo ở phần Chuẩn bị

**Giải thích:**

- application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: nhật ký các lệnh Simulator nhận được trong lần giải ngân này</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '63f6c6ed-eecf-4b0c-aa96-cdac9f17dcdb' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
    call_name    |             operation_id             | result_status |             recorded_at              
-----------------+--------------------------------------+---------------+--------------------------------------
 FEE_COLLECT     | <UUID của lệnh thu phí>              | SUCCESS       | <thời điểm thu phí>
 CORE_POST       | 7dc9c74a-755c-42a5-ae2a-b3bd911e1282 | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
 CORE_STATUS_GET | 7dc9c74a-755c-42a5-ae2a-b3bd911e1282 | SUCCESS       | <thời điểm nhận lệnh hỏi trạng thái>
(3 rows)
```

- 7dc9c74a-755c-42a5-ae2a-b3bd911e1282: core_trace_no của giao dịch trong Saga ở Thời điểm 1

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
- FEE_COLLECT: lệnh thu phí. Saga thu phí trước khi chuyển tiền.
- CORE_POST: lệnh chuyển tiền. Chỉ có một dòng CORE_POST nghĩa là lệnh chuyển tiền chỉ được gửi một lần. SUCCESS vì Core Banking đã thực hiện, chỉ là câu trả lời tới Saga quá muộn.
- CORE_STATUS_GET: lệnh hỏi trạng thái, chỉ đọc, không chuyển tiền. Cùng operation_id với CORE_POST nghĩa là Saga hỏi đúng lệnh đã gửi.
- recorded_at của CORE_STATUS_GET cách CORE_POST khoảng 7 giây: 2 giây chờ, cộng 5 giây tới next_attempt_at.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân trong Saga, sau khi hoàn tất</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, core_trace_no, core_reference_no, updated_at, next_attempt_at FROM disbursement_transaction WHERE id = '19fb5b9c-f05c-47cd-8e42-b4e3f5692a74'"
```

**Kỳ vọng:**

```text
 execution_status |            core_trace_no             |   core_reference_no   |      updated_at      | next_attempt_at 
------------------+--------------------------------------+-----------------------+----------------------+-----------------
 COMPLETED        | 7dc9c74a-755c-42a5-ae2a-b3bd911e1282 | CORE-9a60d84c2d794252 | <thời điểm hoàn tất> | 
(1 row)
```

- 7dc9c74a-755c-42a5-ae2a-b3bd911e1282: core_trace_no của giao dịch trong Saga ở Thời điểm 1
- CORE-9a60d84c2d794252: host_transaction_id phía Core Banking ở Thời điểm 1

**Giải thích:**

- Cùng câu truy vấn với lần xác minh giao dịch trong Saga ở Thời điểm 1, chạy lại sau khi hồ sơ được giải ngân.
- execution_status COMPLETED: Saga ghi hoàn tất sau khi Core Banking xác nhận đã chuyển tiền.
- core_trace_no không đổi: Saga không tạo lệnh chuyển tiền mới.
- core_reference_no bằng host_transaction_id phía Core Banking: Saga lưu đúng mã giao dịch Core Banking cấp.
- next_attempt_at trống: giao dịch đã xong, worker không còn việc gì với nó.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch phía Core Banking, sau khi hoàn tất</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount, booked_at FROM simulator_core_transaction WHERE client_transaction_ref = '7dc9c74a-755c-42a5-ae2a-b3bd911e1282'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount |           booked_at           
--------------------------------------+-----------------------+--------------------+--------------------+-------------------------------
 7dc9c74a-755c-42a5-ae2a-b3bd911e1282 | CORE-9a60d84c2d794252 | BOOKED             |           50000000 | 2026-12-08 07:46:36.244357+00
(1 row)
```

- 7dc9c74a-755c-42a5-ae2a-b3bd911e1282: core_trace_no của giao dịch trong Saga ở Thời điểm 1
- CORE-9a60d84c2d794252: host_transaction_id phía Core Banking ở Thời điểm 1
- 2026-12-08 07:46:36.244357+00: booked_at phía Core Banking ở Thời điểm 1

**Giải thích:**

- Cùng câu truy vấn với lần xác minh phía Core Banking ở Thời điểm 1, và kết quả giống hệt: vẫn một dòng, Core Banking không nhận thêm lệnh chuyển tiền nào.

</details>


Dòng thời gian, ghép từ dữ liệu trong database của lần chạy này (giờ UTC):

```text
giờ           nguồn                                sự kiện
07:46:36.244  Core Banking (booked_at)             chuyển tiền xong, chưa trả lời Saga
07:46:38.231  Saga (updated_at)                    hết giờ chờ, ghi CORE_TIMEOUT_UNKNOWN
07:46:43.455  nhật ký của Simulator (recorded_at)  Saga hỏi trạng thái (CORE_STATUS_GET)
07:46:43.462  Saga (updated_at)                    ghi COMPLETED với mã của Core Banking
```


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(Core Banking, thu phí)
    Note over Script,Simulator: Chuẩn bị
    Note over Script,Saga: Hồ sơ 50.000.000 VND đã được duyệt và đã ký hợp đồng
    Script ->> Simulator: Bật lỗi giả lập CORE_UNKNOWN_OUTCOME
    Note over Script,Simulator: Thời điểm 1 · Core Banking chuyển tiền nhưng trả lời quá muộn
    Script ->> BFF: Yêu cầu giải ngân
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Saga ->> Simulator: Thu phí
    Simulator -->> Saga: Thu phí thành công
    Saga ->> Simulator: Lệnh chuyển tiền (core_trace_no)
    Note over Simulator: Chuyển tiền ngay, ghi BOOKED
    Note over Saga: Hết 2 giây không có trả lời, ghi CORE_TIMEOUT_UNKNOWN
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSING
    BFF -->> Script: 200, DISBURSING
    Simulator --x Saga: Trả lời sau 5 giây, Saga đã ngừng chờ
    Note over Script,Simulator: Thời điểm 2 · Saga hỏi lại trạng thái, không gửi lại lệnh chuyển tiền
    Saga ->> Simulator: Hỏi trạng thái (cùng core_trace_no)
    Simulator -->> Saga: BOOKED, host_transaction_id
    Note over Saga: Ghi COMPLETED, lưu core_reference_no
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSED
    BFF -->> Script: 200, DISBURSED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Saga ghi "chưa rõ kết quả" (CORE_TIMEOUT_UNKNOWN), không ghi thất bại. Khách hàng vẫn thấy "đang giải ngân".
  - Bằng chứng: xác minh giao dịch trong Saga và lần đọc hồ sơ qua BFF ở Thời điểm 1.
- Saga không gửi lại lệnh chuyển tiền, mà hỏi trạng thái bằng mã tham chiếu cũ.
  - Bằng chứng: nhật ký của Simulator ở Thời điểm 2 có một CORE_POST và một CORE_STATUS_GET, cùng operation_id.
- Saga ghi hoàn tất cùng mã giao dịch Core Banking cấp.
  - Bằng chứng: xác minh giao dịch trong Saga sau khi hoàn tất.
- Phía Core Banking chỉ có đúng một giao dịch cho lần giải ngân này.
  - Bằng chứng: xác minh phía Core Banking sau khi hoàn tất.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

