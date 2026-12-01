# Demo hệ thống thẩm định hồ sơ vay: duyệt, từ chối hoặc chuyển xét duyệt thủ công

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng nộp hồ sơ vay 50.000.000 VND.
- Worker thẩm định trong Saga kiểm tra hồ sơ qua bốn bước: AML (chống rửa tiền), CIC (thông tin tín dụng), eKYC (xác thực danh tính) và Rule Engine (bộ quy tắc ra quyết định).
- Saga chờ mỗi hệ thống bên ngoài tối đa 2 giây.
- Kết quả kiểm tra có thể là đạt, không đạt, hoặc không có câu trả lời.


**Xử lý sai thường gặp**

- Hệ thống bên ngoài không trả lời kịp thì vẫn duyệt hồ sơ.
  - Có thể cho vay khi chưa kiểm tra được tín dụng.
- Hệ thống bên ngoài không trả lời kịp thì từ chối hồ sơ.
  - Khách hàng đủ điều kiện bị từ chối chỉ vì lỗi kỹ thuật.
- Đã đủ lý do từ chối mà vẫn gọi tiếp các bước sau.
  - Tốn thêm chi phí và thời gian gọi hệ thống bên ngoài.


**Xử lý đúng (kỳ vọng)**

- Mọi bước đều đạt: hồ sơ APPROVED, số tiền được duyệt bằng số tiền đề nghị.
- AML trùng khớp nghiêm trọng: hồ sơ REJECTED ngay, không gọi CIC, eKYC và Rule Engine.
- CIC không trả lời trong 2 giây: hồ sơ MANUAL_REVIEW để nhân viên xem xét, không gọi các bước sau.
- Rule Engine từ chối: hồ sơ REJECTED sau khi đã gọi đủ bốn bước.


**Tổng quan cách làm của script**

1. Chuẩn bị tài khoản nhận tiền và một chứng từ thu nhập.
2. Thời điểm 1: nộp hồ sơ khi mọi hệ thống bình thường.
3. Thời điểm 2: bật lỗi giả lập AML_HARD_HIT, rồi nộp một hồ sơ mới.
4. Thời điểm 3: bật lỗi giả lập CIC_TIMEOUT, rồi nộp một hồ sơ mới.
5. Thời điểm 4: bật lỗi giả lập RULE_REJECT, rồi nộp một hồ sơ mới.
6. Sau mỗi thao tác, đọc database của Saga hoặc nhật ký của Simulator.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


Script đọc tài khoản nhận tiền từ dashboard và upload một chứng từ thu nhập (không in request).


<details>
<summary><b>Hướng dẫn xác minh: chứng từ đã upload ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97 | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


### Thời điểm 1 · Mọi bước đều đạt: hồ sơ được duyệt

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: fd1bed7d-81ac-490c-9f66-9f4f2ad9695e

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "<UUID của hồ sơ mới>",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "<thời điểm nộp hồ sơ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

**Giải thích:**

- 202 Accepted: BFF trả lời ngay khi hồ sơ được nhận, không chờ thẩm định.
- applicationStatus PENDING_EVALUATION: hồ sơ đang chờ worker thẩm định.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "7dc4e826-d0e0-48fa-9f2e-bfbccca0141d",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-01T03:37:58.096807Z"
  },
  "meta": {
    "correlationId": "fffa5f0d-4357-4f70-93d9-c58279d31741",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '7dc4e826-d0e0-48fa-9f2e-bfbccca0141d'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 7dc4e826-d0e0-48fa-9f2e-bfbccca0141d |         50000000 |          24 | DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97
(1 row)
```

- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- 7dc4e826-d0e0-48fa-9f2e-bfbccca0141d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/7dc4e826-d0e0-48fa-9f2e-bfbccca0141d
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "7dc4e826-d0e0-48fa-9f2e-bfbccca0141d",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "APPROVED",
    "contractSigned": false,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 7dc4e826-d0e0-48fa-9f2e-bfbccca0141d: loanApplicationId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- applicationStatus APPROVED, approvedAmount bằng requestedAmount: hồ sơ được duyệt đủ số tiền.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "7dc4e826-d0e0-48fa-9f2e-bfbccca0141d",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "APPROVED",
    "contractSigned": false,
    "submittedAt": "2026-12-01T03:37:58.096807Z",
    "updatedAt": "2026-12-01T03:37:58.443044Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "66771128-3df2-499c-94e1-0453be41c037",
    "timestamp": "2026-12-01T03:37:59.492316Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '7dc4e826-d0e0-48fa-9f2e-bfbccca0141d'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 7dc4e826-d0e0-48fa-9f2e-bfbccca0141d | APPROVED           |        50000000
(1 row)
```

- 7dc4e826-d0e0-48fa-9f2e-bfbccca0141d: loanApplicationId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '7dc4e826-d0e0-48fa-9f2e-bfbccca0141d'"
```

**Kỳ vọng:**

```text
          correlation_id           | execution_status | current_step | last_outcome_category 
-----------------------------------+------------------+--------------+-----------------------
 <UUID Saga tạo cho lần thẩm định> | COMPLETED        | COMPLETED    | RULE_APPROVE
(1 row)
```

**Giải thích:**

- last_outcome_category RULE_APPROVE: Rule Engine duyệt hồ sơ.
- execution_status COMPLETED: worker đã kết luận xong hồ sơ này.
- correlation_id: mã Saga tạo cho lần thẩm định và gửi kèm mọi lệnh gọi ra ngoài. Mã này khác meta.correlationId của request nộp hồ sơ.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi thẩm định hồ sơ ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '53aab493-08f4-43b7-85e9-760dfe345435' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
   call_name   | result_status |            recorded_at            
---------------+---------------+-----------------------------------
 AML_SCREEN    | SUCCESS       | <thời điểm nhận lệnh AML>
 CIC_INQUIRY   | SUCCESS       | <thời điểm nhận lệnh CIC>
 EKYC_VERIFY   | SUCCESS       | <thời điểm nhận lệnh eKYC>
 RULE_EVALUATE | SUCCESS       | <thời điểm nhận lệnh Rule Engine>
(4 rows)
```

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
- Worker gọi đủ bốn bước theo thứ tự, mỗi bước một lần.

</details>


### Thời điểm 2 · AML phát hiện trùng khớp nghiêm trọng: từ chối ngay


Script bật lỗi giả lập AML_HARD_HIT trên Simulator. Lúc này AML trả kết quả trùng khớp nghiêm trọng (HARD_HIT).


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile |             updated_at             
----------------+------------------------------------
 AML_HARD_HIT   | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên AML_HARD_HIT có hiệu lực ngay.

</details>

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 9f06a7fe-adb0-4687-8eab-9eb2fd8b26cb

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "<UUID của hồ sơ mới>",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "<thời điểm nộp hồ sơ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

**Giải thích:**

- 202 Accepted: BFF trả lời ngay khi hồ sơ được nhận, không chờ thẩm định.
- applicationStatus PENDING_EVALUATION: hồ sơ đang chờ worker thẩm định.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "e13ce769-0efb-4475-8e1a-9a44425e7f3c",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-01T03:38:02.217568Z"
  },
  "meta": {
    "correlationId": "6db0d444-9757-4c53-91d6-7dab0dbdf1d0",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = 'e13ce769-0efb-4475-8e1a-9a44425e7f3c'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 e13ce769-0efb-4475-8e1a-9a44425e7f3c |         50000000 |          24 | DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97
(1 row)
```

- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- e13ce769-0efb-4475-8e1a-9a44425e7f3c: loanApplicationId trong response BFF trả về ở Thời điểm 2
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/e13ce769-0efb-4475-8e1a-9a44425e7f3c
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "e13ce769-0efb-4475-8e1a-9a44425e7f3c",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- e13ce769-0efb-4475-8e1a-9a44425e7f3c: loanApplicationId trong response BFF trả về ở Thời điểm 2

**Giải thích:**

- applicationStatus REJECTED, approvedAmount null: hồ sơ bị từ chối, không có số tiền được duyệt.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "e13ce769-0efb-4475-8e1a-9a44425e7f3c",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "2026-12-01T03:38:02.217568Z",
    "updatedAt": "2026-12-01T03:38:02.548339Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "506ca646-6769-4e9c-998f-e9108e09985c",
    "timestamp": "2026-12-01T03:38:02.972590Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = 'e13ce769-0efb-4475-8e1a-9a44425e7f3c'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 e13ce769-0efb-4475-8e1a-9a44425e7f3c | REJECTED           | 
(1 row)
```

- e13ce769-0efb-4475-8e1a-9a44425e7f3c: loanApplicationId trong response BFF trả về ở Thời điểm 2

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = 'e13ce769-0efb-4475-8e1a-9a44425e7f3c'"
```

**Kỳ vọng:**

```text
          correlation_id           | execution_status | current_step | last_outcome_category 
-----------------------------------+------------------+--------------+-----------------------
 <UUID Saga tạo cho lần thẩm định> | COMPLETED        | COMPLETED    | AML_REJECT
(1 row)
```

**Giải thích:**

- last_outcome_category AML_REJECT: hồ sơ bị từ chối ở bước AML.
- execution_status COMPLETED: worker đã kết luận xong hồ sơ này.
- correlation_id: mã Saga tạo cho lần thẩm định và gửi kèm mọi lệnh gọi ra ngoài. Mã này khác meta.correlationId của request nộp hồ sơ.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi thẩm định hồ sơ ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '779dcd4a-b18f-4426-ba93-37a9f1045f53' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
 call_name  |   result_status   |        recorded_at        
------------+-------------------+---------------------------
 AML_SCREEN | BUSINESS_REJECTED | <thời điểm nhận lệnh AML>
(1 row)
```

**Giải thích:**

- Chỉ có một dòng AML_SCREEN: kết quả AML đã đủ để từ chối, nên worker không gọi CIC, eKYC và Rule Engine.

</details>


### Thời điểm 3 · CIC không trả lời kịp: chuyển xét duyệt thủ công


Script bật lỗi giả lập CIC_TIMEOUT trên Simulator. Lúc này CIC không trả lời trong thời gian Saga chờ.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile |             updated_at             
----------------+------------------------------------
 CIC_TIMEOUT    | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên CIC_TIMEOUT có hiệu lực ngay.

</details>

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 6ae2f5e4-cd6d-44a5-a776-8c5509bcb709

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "<UUID của hồ sơ mới>",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "<thời điểm nộp hồ sơ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

**Giải thích:**

- 202 Accepted: BFF trả lời ngay khi hồ sơ được nhận, không chờ thẩm định.
- applicationStatus PENDING_EVALUATION: hồ sơ đang chờ worker thẩm định.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "9b52086f-e819-4f83-b133-9469473108b2",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-01T03:38:05.697942Z"
  },
  "meta": {
    "correlationId": "9e969792-321b-49aa-81ae-10352e6d93c1",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '9b52086f-e819-4f83-b133-9469473108b2'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 9b52086f-e819-4f83-b133-9469473108b2 |         50000000 |          24 | DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97
(1 row)
```

- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- 9b52086f-e819-4f83-b133-9469473108b2: loanApplicationId trong response BFF trả về ở Thời điểm 3
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/9b52086f-e819-4f83-b133-9469473108b2
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "9b52086f-e819-4f83-b133-9469473108b2",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "MANUAL_REVIEW",
    "contractSigned": false,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 9b52086f-e819-4f83-b133-9469473108b2: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- applicationStatus MANUAL_REVIEW: Saga không biết kết quả tín dụng, nên không tự duyệt và không tự từ chối.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "9b52086f-e819-4f83-b133-9469473108b2",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "MANUAL_REVIEW",
    "contractSigned": false,
    "submittedAt": "2026-12-01T03:38:05.697942Z",
    "updatedAt": "2026-12-01T03:38:08.122264Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "eab1e66a-5559-467f-b166-da88c424b218",
    "timestamp": "2026-12-01T03:38:08.248769Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '9b52086f-e819-4f83-b133-9469473108b2'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 9b52086f-e819-4f83-b133-9469473108b2 | MANUAL_REVIEW      | 
(1 row)
```

- 9b52086f-e819-4f83-b133-9469473108b2: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '9b52086f-e819-4f83-b133-9469473108b2'"
```

**Kỳ vọng:**

```text
          correlation_id           | execution_status | current_step | last_outcome_category 
-----------------------------------+------------------+--------------+-----------------------
 <UUID Saga tạo cho lần thẩm định> | COMPLETED        | COMPLETED    | CIC_UNCERTAIN
(1 row)
```

**Giải thích:**

- last_outcome_category CIC_UNCERTAIN: hồ sơ chuyển xét duyệt thủ công vì kết quả CIC chưa rõ.
- execution_status COMPLETED: worker đã kết luận xong hồ sơ này.
- correlation_id: mã Saga tạo cho lần thẩm định và gửi kèm mọi lệnh gọi ra ngoài. Mã này khác meta.correlationId của request nộp hồ sơ.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi thẩm định hồ sơ ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '55d53725-395f-48a3-9875-b4eece9231fe' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |     result_status     |        recorded_at        
-------------+-----------------------+---------------------------
 AML_SCREEN  | SUCCESS               | <thời điểm nhận lệnh AML>
 CIC_INQUIRY | TECHNICAL_UNCERTAINTY | <thời điểm nhận lệnh CIC>
(2 rows)
```

**Giải thích:**

- CIC_INQUIRY TECHNICAL_UNCERTAINTY: lệnh CIC không có kết quả nghiệp vụ.
- Không có EKYC_VERIFY và RULE_EVALUATE: worker dừng sau CIC.

</details>


### Thời điểm 4 · Rule Engine từ chối: từ chối sau khi đã qua ba bước kiểm tra


Script bật lỗi giả lập RULE_REJECT trên Simulator. Lúc này Rule Engine từ chối hồ sơ.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile |             updated_at             
----------------+------------------------------------
 RULE_REJECT    | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên RULE_REJECT có hiệu lực ngay.

</details>

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: c12ff8c1-52ef-4bf5-9433-f814923d032d

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "<UUID của hồ sơ mới>",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "<thời điểm nộp hồ sơ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

**Giải thích:**

- 202 Accepted: BFF trả lời ngay khi hồ sơ được nhận, không chờ thẩm định.
- applicationStatus PENDING_EVALUATION: hồ sơ đang chờ worker thẩm định.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "6e2a29a9-1bee-4d3a-82fd-9e65fd903732",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-01T03:38:12.109091Z"
  },
  "meta": {
    "correlationId": "227ba26e-daf5-4a9a-b7b9-acfb68b615cd",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '6e2a29a9-1bee-4d3a-82fd-9e65fd903732'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 6e2a29a9-1bee-4d3a-82fd-9e65fd903732 |         50000000 |          24 | DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97
(1 row)
```

- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị
- 6e2a29a9-1bee-4d3a-82fd-9e65fd903732: loanApplicationId trong response BFF trả về ở Thời điểm 4
- DMS-OBJ-7ebaad8c2035467f8c5647bb1b07eb97: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/6e2a29a9-1bee-4d3a-82fd-9e65fd903732
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6e2a29a9-1bee-4d3a-82fd-9e65fd903732",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "<thời điểm nộp hồ sơ>",
    "updatedAt": "<thời điểm cập nhật hồ sơ>",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 6e2a29a9-1bee-4d3a-82fd-9e65fd903732: loanApplicationId trong response BFF trả về ở Thời điểm 4

**Giải thích:**

- applicationStatus REJECTED: AML, CIC và eKYC đều đạt, nhưng quyết định cuối cùng thuộc về Rule Engine.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6e2a29a9-1bee-4d3a-82fd-9e65fd903732",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "2026-12-01T03:38:12.109091Z",
    "updatedAt": "2026-12-01T03:38:12.300551Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "3271d75d-b860-47c7-abde-02885e788a94",
    "timestamp": "2026-12-01T03:38:13.064999Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '6e2a29a9-1bee-4d3a-82fd-9e65fd903732'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 6e2a29a9-1bee-4d3a-82fd-9e65fd903732 | REJECTED           | 
(1 row)
```

- 6e2a29a9-1bee-4d3a-82fd-9e65fd903732: loanApplicationId trong response BFF trả về ở Thời điểm 4

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '6e2a29a9-1bee-4d3a-82fd-9e65fd903732'"
```

**Kỳ vọng:**

```text
          correlation_id           | execution_status | current_step | last_outcome_category 
-----------------------------------+------------------+--------------+-----------------------
 <UUID Saga tạo cho lần thẩm định> | COMPLETED        | COMPLETED    | RULE_REJECT
(1 row)
```

**Giải thích:**

- last_outcome_category RULE_REJECT: hồ sơ bị từ chối ở bước Rule Engine.
- execution_status COMPLETED: worker đã kết luận xong hồ sơ này.
- correlation_id: mã Saga tạo cho lần thẩm định và gửi kèm mọi lệnh gọi ra ngoài. Mã này khác meta.correlationId của request nộp hồ sơ.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi thẩm định hồ sơ ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '2ce49469-4d85-4f49-a48d-b646b0cf2ceb' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
   call_name   |   result_status   |            recorded_at            
---------------+-------------------+-----------------------------------
 AML_SCREEN    | SUCCESS           | <thời điểm nhận lệnh AML>
 CIC_INQUIRY   | SUCCESS           | <thời điểm nhận lệnh CIC>
 EKYC_VERIFY   | SUCCESS           | <thời điểm nhận lệnh eKYC>
 RULE_EVALUATE | BUSINESS_REJECTED | <thời điểm nhận lệnh Rule Engine>
(4 rows)
```

**Giải thích:**

- Worker gọi đủ bốn bước. Chỉ bước cuối trả kết quả từ chối.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(AML, CIC, eKYC, Rule Engine)
    Note over Script,Simulator: Chuẩn bị
    Note over Script,BFF: Đọc tài khoản nhận tiền, upload chứng từ thu nhập
    Note over Script,Simulator: Thời điểm 1 · Mọi bước đều đạt: hồ sơ được duyệt
    Script ->> BFF: Nộp hồ sơ 50.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Đã nhận hồ sơ
    BFF -->> Script: 202, PENDING_EVALUATION
    Saga ->> Simulator: AML_SCREEN
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: CIC_INQUIRY
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: EKYC_VERIFY
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: RULE_EVALUATE
    Simulator -->> Saga: Duyệt
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: APPROVED
    BFF -->> Script: 200, APPROVED
    Note over Script,Simulator: Thời điểm 2 · AML phát hiện trùng khớp nghiêm trọng: từ chối ngay
    Script ->> Simulator: Bật lỗi giả lập AML_HARD_HIT
    Script ->> BFF: Nộp hồ sơ
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Đã nhận hồ sơ
    BFF -->> Script: 202, PENDING_EVALUATION
    Saga ->> Simulator: AML_SCREEN
    Simulator -->> Saga: HARD_HIT
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: REJECTED
    BFF -->> Script: 200, REJECTED
    Note over Script,Simulator: Thời điểm 3 · CIC không trả lời kịp: chuyển xét duyệt thủ công
    Script ->> Simulator: Bật lỗi giả lập CIC_TIMEOUT
    Script ->> BFF: Nộp hồ sơ
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Đã nhận hồ sơ
    BFF -->> Script: 202, PENDING_EVALUATION
    Saga ->> Simulator: AML_SCREEN
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: CIC_INQUIRY
    Note over Saga: Hết 2 giây không có trả lời
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: MANUAL_REVIEW
    BFF -->> Script: 200, MANUAL_REVIEW
    Note over Script,Simulator: Thời điểm 4 · Rule Engine từ chối: từ chối sau khi đã qua ba bước kiểm tra
    Script ->> Simulator: Bật lỗi giả lập RULE_REJECT
    Script ->> BFF: Nộp hồ sơ
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Đã nhận hồ sơ
    BFF -->> Script: 202, PENDING_EVALUATION
    Saga ->> Simulator: AML_SCREEN
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: CIC_INQUIRY
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: EKYC_VERIFY
    Simulator -->> Saga: Đạt
    Saga ->> Simulator: RULE_EVALUATE
    Simulator -->> Saga: Từ chối
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: REJECTED
    BFF -->> Script: 200, REJECTED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Mọi bước đều đạt: hồ sơ APPROVED, số tiền được duyệt bằng số tiền đề nghị.
  - Bằng chứng: response đọc hồ sơ ở Thời điểm 1.
- AML trùng khớp nghiêm trọng: hồ sơ REJECTED ngay, không gọi CIC, eKYC và Rule Engine.
  - Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 2.
- CIC không trả lời trong 2 giây: hồ sơ MANUAL_REVIEW để nhân viên xem xét, không gọi các bước sau.
  - Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 3.
- Rule Engine từ chối: hồ sơ REJECTED sau khi đã gọi đủ bốn bước.
  - Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 4.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

