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

**Tài liệu highlight Kiểm thử bằng lỗi có chủ đích:** [docs/highlights/fault-injection.md](../../docs/highlights/fault-injection.md)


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
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


### Thời điểm 1 · Mọi bước đều đạt: hồ sơ được duyệt

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 5e513413-9c73-4c66-83a7-b4bc24e35a23

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e",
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
    "loanApplicationId": "7e58eebf-87a4-4e31-a96e-663c3a07721c",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:14.779707Z"
  },
  "meta": {
    "correlationId": "230b0cd2-f886-4791-9d68-6a3bdb9d098d",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '7e58eebf-87a4-4e31-a96e-663c3a07721c'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 7e58eebf-87a4-4e31-a96e-663c3a07721c |         50000000 |          24 | DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e
(1 row)
```

- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- 7e58eebf-87a4-4e31-a96e-663c3a07721c: loanApplicationId trong response BFF trả về ở Thời điểm 1
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/7e58eebf-87a4-4e31-a96e-663c3a07721c
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "7e58eebf-87a4-4e31-a96e-663c3a07721c",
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

- 7e58eebf-87a4-4e31-a96e-663c3a07721c: loanApplicationId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- applicationStatus APPROVED, approvedAmount bằng requestedAmount: hồ sơ được duyệt đủ số tiền.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "7e58eebf-87a4-4e31-a96e-663c3a07721c",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "APPROVED",
    "contractSigned": false,
    "submittedAt": "2026-12-08T07:45:14.779707Z",
    "updatedAt": "2026-12-08T07:45:15.281590Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "aa18ef62-e9aa-40e1-8df9-1103ead185c2",
    "timestamp": "2026-12-08T07:45:15.551335Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '7e58eebf-87a4-4e31-a96e-663c3a07721c'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 7e58eebf-87a4-4e31-a96e-663c3a07721c | APPROVED           |        50000000
(1 row)
```

- 7e58eebf-87a4-4e31-a96e-663c3a07721c: loanApplicationId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '7e58eebf-87a4-4e31-a96e-663c3a07721c'"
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
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '813cce8e-22ee-40c8-9b09-e8c646381590' ORDER BY recorded_at"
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
X-Idempotency-Key: 0a41ae02-7117-4e13-a5e7-526e91daf459

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e",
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
    "loanApplicationId": "e626ef18-3b87-4787-a45f-f8b8beeda042",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:18.213378Z"
  },
  "meta": {
    "correlationId": "d9451b14-a2df-49ec-8a01-b4c64ff9b019",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = 'e626ef18-3b87-4787-a45f-f8b8beeda042'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 e626ef18-3b87-4787-a45f-f8b8beeda042 |         50000000 |          24 | DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e
(1 row)
```

- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- e626ef18-3b87-4787-a45f-f8b8beeda042: loanApplicationId trong response BFF trả về ở Thời điểm 2
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/e626ef18-3b87-4787-a45f-f8b8beeda042
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "e626ef18-3b87-4787-a45f-f8b8beeda042",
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

- e626ef18-3b87-4787-a45f-f8b8beeda042: loanApplicationId trong response BFF trả về ở Thời điểm 2

**Giải thích:**

- applicationStatus REJECTED, approvedAmount null: hồ sơ bị từ chối, không có số tiền được duyệt.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "e626ef18-3b87-4787-a45f-f8b8beeda042",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "2026-12-08T07:45:18.213378Z",
    "updatedAt": "2026-12-08T07:45:18.359859Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "667728ff-55a9-43d3-8a8c-981216cf762c",
    "timestamp": "2026-12-08T07:45:19.471174Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = 'e626ef18-3b87-4787-a45f-f8b8beeda042'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 e626ef18-3b87-4787-a45f-f8b8beeda042 | REJECTED           | 
(1 row)
```

- e626ef18-3b87-4787-a45f-f8b8beeda042: loanApplicationId trong response BFF trả về ở Thời điểm 2

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = 'e626ef18-3b87-4787-a45f-f8b8beeda042'"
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
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'f9f31789-f168-485d-90e6-b0bfa9582cdf' ORDER BY recorded_at"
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
X-Idempotency-Key: 71bda9db-ee9c-41cd-96b4-823731bc4e69

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e",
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
    "loanApplicationId": "6d3d4ee4-5ae2-403d-862b-50918f4e6ea5",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:22.840274Z"
  },
  "meta": {
    "correlationId": "b59dd950-7c8e-4e94-b818-a7fe487e9283",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '6d3d4ee4-5ae2-403d-862b-50918f4e6ea5'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 6d3d4ee4-5ae2-403d-862b-50918f4e6ea5 |         50000000 |          24 | DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e
(1 row)
```

- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- 6d3d4ee4-5ae2-403d-862b-50918f4e6ea5: loanApplicationId trong response BFF trả về ở Thời điểm 3
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/6d3d4ee4-5ae2-403d-862b-50918f4e6ea5
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6d3d4ee4-5ae2-403d-862b-50918f4e6ea5",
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

- 6d3d4ee4-5ae2-403d-862b-50918f4e6ea5: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- applicationStatus MANUAL_REVIEW: Saga không biết kết quả tín dụng, nên không tự duyệt và không tự từ chối.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6d3d4ee4-5ae2-403d-862b-50918f4e6ea5",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "MANUAL_REVIEW",
    "contractSigned": false,
    "submittedAt": "2026-12-08T07:45:22.840274Z",
    "updatedAt": "2026-12-08T07:45:25.105457Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "507d0be4-6117-4c65-b12f-a89d031ff0c7",
    "timestamp": "2026-12-08T07:45:25.593751Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '6d3d4ee4-5ae2-403d-862b-50918f4e6ea5'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 6d3d4ee4-5ae2-403d-862b-50918f4e6ea5 | MANUAL_REVIEW      | 
(1 row)
```

- 6d3d4ee4-5ae2-403d-862b-50918f4e6ea5: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '6d3d4ee4-5ae2-403d-862b-50918f4e6ea5'"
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
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '05a45594-f872-4d5d-b429-c569ab7ea930' ORDER BY recorded_at"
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
X-Idempotency-Key: 95a12e09-990a-4247-b28a-742395d657a9

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e",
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
    "loanApplicationId": "406884ae-9699-4986-afd5-213447d57f1a",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:28.808248Z"
  },
  "meta": {
    "correlationId": "c943df42-e9c2-49fa-af4b-58b1503d06c9",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '406884ae-9699-4986-afd5-213447d57f1a'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | term_months |               document_id                
--------------------------------------+------------------+-------------+------------------------------------------
 406884ae-9699-4986-afd5-213447d57f1a |         50000000 |          24 | DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e
(1 row)
```

- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị
- 406884ae-9699-4986-afd5-213447d57f1a: loanApplicationId trong response BFF trả về ở Thời điểm 4
- DMS-OBJ-86b8bf81372a4983ae0db7ddf38f527e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Hồ sơ đã được lưu trong Saga đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


Script chờ worker thẩm định xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/406884ae-9699-4986-afd5-213447d57f1a
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "406884ae-9699-4986-afd5-213447d57f1a",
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

- 406884ae-9699-4986-afd5-213447d57f1a: loanApplicationId trong response BFF trả về ở Thời điểm 4

**Giải thích:**

- applicationStatus REJECTED: AML, CIC và eKYC đều đạt, nhưng quyết định cuối cùng thuộc về Rule Engine.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "406884ae-9699-4986-afd5-213447d57f1a",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": null,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "REJECTED",
    "contractSigned": false,
    "submittedAt": "2026-12-08T07:45:28.808248Z",
    "updatedAt": "2026-12-08T07:45:29.281437Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "7da82928-9f65-4e6d-9b53-c0930aade78c",
    "timestamp": "2026-12-08T07:45:29.758318Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: kết quả hồ sơ trong Saga ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '406884ae-9699-4986-afd5-213447d57f1a'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 406884ae-9699-4986-afd5-213447d57f1a | REJECTED           | 
(1 row)
```

- 406884ae-9699-4986-afd5-213447d57f1a: loanApplicationId trong response BFF trả về ở Thời điểm 4

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, current_step, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '406884ae-9699-4986-afd5-213447d57f1a'"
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
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '41ae3a3f-c38f-4899-bbe9-406aa935f07f' ORDER BY recorded_at"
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

