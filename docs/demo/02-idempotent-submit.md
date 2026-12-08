# Demo hệ thống xử lý khi ứng dụng gửi lại request nộp hồ sơ

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng nộp hồ sơ vay trên ứng dụng di động.
- Mạng chập chờn, ứng dụng không nhận được response nên gửi lại request. Có khi nhiều request giống nhau đến cùng lúc.
- Mỗi lần nộp hồ sơ, ứng dụng gửi kèm một UUID v4 trong header X-Idempotency-Key. Khi gửi lại, ứng dụng dùng lại đúng key đó.


**Xử lý sai thường gặp**

- Cứ nhận được request là tạo một hồ sơ mới.
  - Khách hàng có nhiều hồ sơ vay cho một lần nộp.
- Kiểm tra key đã có chưa rồi mới ghi, database không có ràng buộc duy nhất.
  - Các request đến cùng lúc đều thấy chưa có key, nên cùng tạo hồ sơ.
- Chỉ so key, không so nội dung request.
  - Request đổi số tiền vay nhận lại kết quả cũ, khách hàng tưởng số tiền mới đã được nhận.


**Xử lý đúng (kỳ vọng)**

- Gửi lại cùng key, cùng nội dung: nhận lại đúng hồ sơ cũ, được đánh dấu idempotencyReplayed true.
- Cùng key nhưng khác nội dung: HTTP 409 IDEMPOTENCY_PAYLOAD_CONFLICT, hồ sơ cũ không đổi.
- Nhiều request cùng key đến cùng lúc: chỉ một request tạo hồ sơ, tất cả nhận về cùng một hồ sơ.
- Thiếu key, key không phải UUID v4 hoặc không có token: BFF từ chối, không tạo hồ sơ.

**Tài liệu highlight Idempotency:** [docs/highlights/idempotency.md](../../docs/highlights/idempotency.md)


**Tổng quan cách làm của script**

1. Thời điểm 1: nộp hồ sơ 50.000.000 VND với một key mới.
2. Thời điểm 2: gửi lại đúng request đó.
3. Thời điểm 3: dùng lại key đó nhưng đổi số tiền thành 80.000.000 VND.
4. Thời điểm 4: gửi cùng lúc 5 request giống nhau với một key mới.
5. Thời điểm 5: gửi ba request sai.
6. Sau mỗi thao tác, đọc database của Saga để biết có những hồ sơ và bản ghi idempotency nào.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


Script đọc tài khoản nhận tiền từ dashboard và upload một chứng từ thu nhập (không in request).


<details>
<summary><b>Hướng dẫn xác minh: chứng từ đã upload ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6 | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


### Thời điểm 1 · Nộp hồ sơ lần đầu

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 1158c4b3-1195-41fe-b911-a1215771b7b5

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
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

- 202 Accepted: hồ sơ đã được nhận, việc thẩm định chạy ở nền.
- idempotencyReplayed false: đây là lần xử lý thật.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "ddbd47d3-82d6-4b16-bcbb-40fb909d012d",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:03.105394Z"
  },
  "meta": {
    "correlationId": "cf204d78-3953-464b-a7ed-a6f3910860fc",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:03.35882+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |         request_hash          
--------------------------------------+------------------+--------------------------------------+-------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | <mã băm của nội dung request>
(1 row)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- Có một hồ sơ, gắn với bản ghi idempotency của key vừa gửi.
- request_hash: mã băm của nội dung request. Saga so mã này để biết request gửi lại có đổi nội dung hay không.

</details>


### Thời điểm 2 · Gửi lại đúng request đó


Script gửi lại request, cùng key và cùng nội dung, như khi ứng dụng không nhận được response lần đầu.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 1158c4b3-1195-41fe-b911-a1215771b7b5

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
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
    "loanApplicationId": "ddbd47d3-82d6-4b16-bcbb-40fb909d012d",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:03.105394Z"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": true
  }
}
```

- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 2026-12-08T07:45:03.105394Z: submittedAt trong response BFF trả về ở Thời điểm 1

**Giải thích:**

- loanApplicationId và submittedAt giống lần đầu: Saga trả lại kết quả đã lưu, không tạo hồ sơ mới.
- idempotencyReplayed true: đây là kết quả gửi lại.
- applicationStatus PENDING_EVALUATION là trạng thái tại lúc nhận hồ sơ, được lưu cùng kết quả của lần đầu.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "ddbd47d3-82d6-4b16-bcbb-40fb909d012d",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:45:03.105394Z"
  },
  "meta": {
    "correlationId": "501e912f-8f24-4105-9ea7-c43ab5a5d5da",
    "idempotencyReplayed": true
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:04.941062+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
(1 row)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1

**Giải thích:**

- Vẫn một dòng, giống Thời điểm 1: gửi lại không tạo hồ sơ mới và không tạo bản ghi idempotency mới.

</details>


### Thời điểm 3 · Dùng lại key cũ nhưng đổi số tiền vay


Script gửi lại với key của Thời điểm 1, số tiền vay đổi thành 80.000.000 VND.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 1158c4b3-1195-41fe-b911-a1215771b7b5

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 80000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "IDEMPOTENCY_PAYLOAD_CONFLICT",
    "message": "The idempotency key was used with different data",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Giải thích:**

- 409 Conflict: cùng key nhưng nội dung khác là lỗi của phía gửi.
- retryable false: gửi lại y như vậy sẽ vẫn lỗi, ứng dụng phải dùng key mới.

**Thực tế:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "IDEMPOTENCY_PAYLOAD_CONFLICT",
    "message": "The idempotency key was used with different data",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "89f4d8c6-7d10-4656-a499-4759a70163cb",
    "timestamp": "2026-12-08T07:45:05.748158Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:06.048856+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
(1 row)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1

**Giải thích:**

- Vẫn một dòng: không có hồ sơ 80.000.000 nào được tạo.
- requested_amount và request_hash không đổi: hồ sơ cũ và bản ghi idempotency không bị ghi đè.

</details>


### Thời điểm 4 · 5 request cùng key gửi đồng thời


Script gửi cùng lúc 5 request POST /api/v1/loan-applications, số tiền vay 30.000.000 VND, cùng X-Idempotency-Key 8165895f-127c-44e6-9be2-457f5738c2ac.


**Kết quả của 5 request**

**Kỳ vọng:**

```text
 HTTP | idempotencyReplayed |          loanApplicationId           
------+---------------------+--------------------------------------
  202 | false               | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
(5 rows)
```

- 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1: loanApplicationId của request được xử lý thật ở Thời điểm 4

**Giải thích:**

- Cả 5 request đều nhận 202.
- Đúng một dòng idempotencyReplayed false: chỉ một request tạo hồ sơ.
- Cả 5 dòng cùng một loanApplicationId: các request còn lại nhận lại hồ sơ đó.
- Bảng xếp request được xử lý thật lên đầu. Request nào được xử lý thật thay đổi giữa các lần chạy.

**Thực tế:**

```text
 HTTP | idempotencyReplayed |          loanApplicationId           
------+---------------------+--------------------------------------
  202 | false               | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
  202 | true                | 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1
(5 rows)
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:07.818628+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1 |         30000000 | 8165895f-127c-44e6-9be2-457f5738c2ac | <mã băm của nội dung request>
(2 rows)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1
- 8165895f-127c-44e6-9be2-457f5738c2ac: X-Idempotency-Key script gửi ở Thời điểm 4
- 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1: loanApplicationId của request được xử lý thật ở Thời điểm 4

**Giải thích:**

- Chỉ thêm một dòng: 5 request cùng key tạo đúng một hồ sơ.
- Ràng buộc UNIQUE (khách hàng, thao tác, key) trong database chỉ cho một request ghi được bản ghi idempotency.

</details>


### Thời điểm 5 · Request sai bị BFF từ chối


**1. Script gửi request không có X-Idempotency-Key**

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 400 Bad Request

{
  "error": {
    "code": "IDEMPOTENCY_KEY_REQUIRED",
    "message": "The idempotency key is required",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Thực tế:**

```http
HTTP 400 Bad Request

{
  "error": {
    "code": "IDEMPOTENCY_KEY_REQUIRED",
    "message": "The idempotency key is required",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "d52eb8ff-c85a-4481-8ecc-59a8e625a2da",
    "timestamp": "2026-12-08T07:45:09.030982Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 5, request thiếu key</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:09.333447+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1 |         30000000 | 8165895f-127c-44e6-9be2-457f5738c2ac | 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508
(2 rows)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1
- 8165895f-127c-44e6-9be2-457f5738c2ac: X-Idempotency-Key script gửi ở Thời điểm 4
- 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1: loanApplicationId của request được xử lý thật ở Thời điểm 4
- 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508: request_hash của key dùng cho 5 request ở Thời điểm 4

**Giải thích:**

- Vẫn hai dòng, giống Thời điểm 4: request thiếu key không tạo hồ sơ.

</details>


**2. Script gửi key không phải UUID v4**

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: order-12345

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 400 Bad Request

{
  "error": {
    "code": "IDEMPOTENCY_KEY_INVALID",
    "message": "The idempotency key is invalid",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Thực tế:**

```http
HTTP 400 Bad Request

{
  "error": {
    "code": "IDEMPOTENCY_KEY_INVALID",
    "message": "The idempotency key is invalid",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "abce0814-b253-407d-a348-1b876d156aac",
    "timestamp": "2026-12-08T07:45:10.177139Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 5, key không phải UUID v4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:10.476296+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1 |         30000000 | 8165895f-127c-44e6-9be2-457f5738c2ac | 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508
(2 rows)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1
- 8165895f-127c-44e6-9be2-457f5738c2ac: X-Idempotency-Key script gửi ở Thời điểm 4
- 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1: loanApplicationId của request được xử lý thật ở Thời điểm 4
- 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508: request_hash của key dùng cho 5 request ở Thời điểm 4

**Giải thích:**

- Vẫn hai dòng: request có key sai định dạng không tạo hồ sơ.

</details>


**3. Script gửi request không có token đăng nhập**

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
X-Idempotency-Key: 99f7661b-a49b-416f-8baf-70b49bdf731b

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-6227f84976d647a0a7d1187c69cf87f6",
      "documentType": "INCOME_PROOF"
    }
  ]
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 401 Unauthorized

{
  "error": {
    "code": "UNAUTHORIZED",
    "message": "Authentication is required",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Thực tế:**

```http
HTTP 401 Unauthorized

{
  "error": {
    "code": "UNAUTHORIZED",
    "message": "Authentication is required",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "6a264842-2720-48c9-8e10-a11131a9aacf",
    "timestamp": "2026-12-08T07:45:11.389824Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ và bản ghi idempotency sau Thời điểm 5, request không có token</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id AS loan_application_id, a.requested_amount, r.idempotency_key, r.request_hash FROM loan_application a LEFT JOIN idempotency_record r ON r.resource_id = a.id AND r.operation_type = 'SUBMIT_APPLICATION' WHERE a.customer_subject = 'customer-user-001' AND a.created_at BETWEEN '2026-12-08 07:45:01.934277+00' AND '2026-12-08 07:45:11.721855+00' ORDER BY a.created_at"
```

**Kỳ vọng:**

```text
         loan_application_id          | requested_amount |           idempotency_key            |                           request_hash                           
--------------------------------------+------------------+--------------------------------------+------------------------------------------------------------------
 ddbd47d3-82d6-4b16-bcbb-40fb909d012d |         50000000 | 1158c4b3-1195-41fe-b911-a1215771b7b5 | 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc
 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1 |         30000000 | 8165895f-127c-44e6-9be2-457f5738c2ac | 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508
(2 rows)
```

- 1158c4b3-1195-41fe-b911-a1215771b7b5: X-Idempotency-Key script gửi ở Thời điểm 1
- ddbd47d3-82d6-4b16-bcbb-40fb909d012d: loanApplicationId trong response BFF trả về ở Thời điểm 1
- 05e8933ca3b23dcc4f313dac1295d9aba516732f9a81d420bc11d887012ee2fc: request_hash trong database của Saga ở Thời điểm 1
- 8165895f-127c-44e6-9be2-457f5738c2ac: X-Idempotency-Key script gửi ở Thời điểm 4
- 1b496ac0-00e9-400f-aecf-6e6c5e3e74c1: loanApplicationId của request được xử lý thật ở Thời điểm 4
- 01b275db1f07229fa1e81d3cb9439e4e27631603c324899b34b6e958f7a6c508: request_hash của key dùng cho 5 request ở Thời điểm 4

**Giải thích:**

- Vẫn hai dòng: request không có token không tạo hồ sơ.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    Note over Script,Saga: Chuẩn bị
    Note over Script,BFF: Đọc tài khoản nhận tiền, upload chứng từ thu nhập
    Note over Script,Saga: Thời điểm 1 · Nộp hồ sơ lần đầu
    Script ->> BFF: Nộp hồ sơ 50.000.000 VND, key mới
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Note over Saga: Tạo hồ sơ, lưu bản ghi idempotency
    Saga -->> BFF: Hồ sơ mới
    BFF -->> Script: 202, idempotencyReplayed false
    Note over Script,Saga: Thời điểm 2 · Gửi lại đúng request đó
    Script ->> BFF: Cùng key, cùng nội dung
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Kết quả đã lưu
    BFF -->> Script: 202, idempotencyReplayed true
    Note over Script,Saga: Thời điểm 3 · Dùng lại key cũ nhưng đổi số tiền vay
    Script ->> BFF: Cùng key, 80.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Note over Saga: Mã băm khác với bản ghi đã lưu
    Saga -->> BFF: Từ chối
    BFF -->> Script: 409, IDEMPOTENCY_PAYLOAD_CONFLICT
    Note over Script,Saga: Thời điểm 4 · 5 request cùng key gửi đồng thời
    Script ->> BFF: 5 request cùng lúc, key mới
    BFF ->> Saga: Chuyển 5 yêu cầu nộp hồ sơ
    Note over Saga: Một request tạo hồ sơ, 4 request đọc kết quả đó
    Saga -->> BFF: Cùng một hồ sơ
    BFF -->> Script: 5 response 202
    Note over Script,Saga: Thời điểm 5 · Request sai bị BFF từ chối
    Script ->> BFF: Thiếu key
    BFF -->> Script: 400, IDEMPOTENCY_KEY_REQUIRED
    Script ->> BFF: Key không phải UUID v4
    BFF -->> Script: 400, IDEMPOTENCY_KEY_INVALID
    Script ->> BFF: Không có token
    BFF -->> Script: 401, UNAUTHORIZED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Gửi lại cùng key, cùng nội dung: nhận lại đúng hồ sơ cũ, được đánh dấu idempotencyReplayed true.
  - Bằng chứng: response và xác minh ở Thời điểm 2.
- Cùng key nhưng khác nội dung: HTTP 409 IDEMPOTENCY_PAYLOAD_CONFLICT, hồ sơ cũ không đổi.
  - Bằng chứng: response và xác minh ở Thời điểm 3.
- Nhiều request cùng key đến cùng lúc: chỉ một request tạo hồ sơ, tất cả nhận về cùng một hồ sơ.
  - Bằng chứng: bảng kết quả 5 request và xác minh ở Thời điểm 4.
- Thiếu key, key không phải UUID v4 hoặc không có token: BFF từ chối, không tạo hồ sơ.
  - Bằng chứng: ba response và ba xác minh ở Thời điểm 5.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

