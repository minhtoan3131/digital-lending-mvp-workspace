# Demo hành trình vay trọn vẹn: từ mở ứng dụng đến nhận tiền

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Một khách hàng vay 50.000.000 VND từ đầu đến cuối trên ứng dụng di động.
- Ứng dụng chỉ gọi API công khai của BFF, với token của khách hàng.
- Việc thẩm định và giải ngân chạy ở nền.
- Các hệ thống bên ngoài (CRM, Core Banking, DMS, AML, CIC, eKYC, Rule Engine, dịch vụ thu phí) do Simulator đóng vai.


**Xử lý sai thường gặp**

- Lấy danh tính khách hàng từ body của request.
  - Người dùng có thể mạo danh khách hàng khác.
- Bắt ứng dụng chờ thẩm định hoặc chuyển tiền xong mới trả lời.
  - Request dễ hết giờ chờ, khách hàng không biết kết quả.
- Chuyển tiền khi chưa ký hợp đồng hoặc chưa thu phí.


**Xử lý đúng (kỳ vọng)**

- BFF xác định khách hàng từ token (subject và mã CIF).
- Nộp hồ sơ và xác nhận giải ngân trả 202 ngay, việc xử lý chạy ở nền.
- Thẩm định lần lượt qua AML, CIC, eKYC và Rule Engine, hồ sơ APPROVED.
- Khách hàng ký hợp đồng bằng OTP trước khi giải ngân.
- Giải ngân thu phí trước, chuyển tiền sau, đúng một lần; hồ sơ DISBURSED.

**Danh sách tài liệu highlight:** [docs/highlights/README.md](../../docs/highlights/README.md)


**Tổng quan cách làm của script**

1. Thời điểm 1: đăng nhập và mở dashboard.
2. Thời điểm 2: upload chứng từ thu nhập.
3. Thời điểm 3: nộp hồ sơ vay.
4. Thời điểm 4: chờ thẩm định tự động rồi đọc hồ sơ.
5. Thời điểm 5: ký hợp đồng bằng OTP.
6. Thời điểm 6: xác nhận giải ngân.
7. Thời điểm 7: chờ chuyển tiền rồi đọc hồ sơ.
8. Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.


## Báo cáo kết quả và tiến trình demo


### Thời điểm 1 · Đăng nhập và mở dashboard


Khách hàng đăng nhập qua Keycloak (không in request). Token có sub=customer-user-001 và cifCode=CIF000001.

**→ Script gửi tới BFF**

```http
GET /api/v1/dashboard
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "greeting": {
      "text": "Hello Nguyễn Văn A",
      "sourceStatus": "AVAILABLE"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "AVAILABLE",
      "availableBalance": 25000000,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Giải thích:**

- greeting AVAILABLE: lời chào lấy từ CRM.
- account AVAILABLE: số dư lấy từ Core Banking.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "greeting": {
      "text": "Hello Nguyễn Văn A",
      "sourceStatus": "AVAILABLE"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "AVAILABLE",
      "availableBalance": 25000000,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "48fab950-4331-40d4-8eb6-135a01a98cbe",
    "timestamp": "2026-12-08T07:44:43.707177Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi mở dashboard</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '48fab950-4331-40d4-8eb6-135a01a98cbe' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
    call_name     | result_status |           recorded_at           
------------------+---------------+---------------------------------
 CRM_GET          | SUCCESS       | <thời điểm nhận lệnh CRM>
 CORE_BALANCE_GET | SUCCESS       | <thời điểm nhận lệnh đọc số dư>
(2 rows)
```

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh.
- Để dựng một màn hình, BFF gọi hai hệ thống.

</details>


### Thời điểm 2 · Upload chứng từ thu nhập


File đi qua BFF tới hệ thống lưu tài liệu (DMS). Ứng dụng chỉ giữ lại documentId được trả về.

**→ Script gửi tới BFF**

```http
POST /api/v1/documents
Authorization: Bearer <token của khách hàng>

multipart/form-data
file: <file income-proof.pdf, application/pdf, 13062 byte>
documentType: INCOME_PROOF
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 201 Created

{
  "data": {
    "documentId": "<mã chứng từ DMS cấp>",
    "documentType": "INCOME_PROOF",
    "originalFileName": "income-proof.pdf",
    "contentType": "application/pdf",
    "sizeBytes": 13062,
    "checksumSha256": "6d1b6bad8eabe447572aaed33cc1e7d485c6ec7d2bdd86b85b34db442b772176",
    "uploadedAt": "<thời điểm lưu chứng từ>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

**Giải thích:**

- 201 Created: DMS đã lưu chứng từ.
- sizeBytes và checksumSha256 khớp file trên máy: script tự tính hai giá trị này trước khi gửi.

**Thực tế:**

```http
HTTP 201 Created

{
  "data": {
    "documentId": "DMS-OBJ-45e324704d314848bde1b0bbbae99fb6",
    "documentType": "INCOME_PROOF",
    "originalFileName": "income-proof.pdf",
    "contentType": "application/pdf",
    "sizeBytes": 13062,
    "checksumSha256": "6d1b6bad8eabe447572aaed33cc1e7d485c6ec7d2bdd86b85b34db442b772176",
    "uploadedAt": "2026-12-08T07:44:45.579876Z"
  },
  "meta": {
    "correlationId": "be006d34-ed9b-41db-bf4c-83effa988561",
    "timestamp": "2026-12-08T07:44:45.551702Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: chứng từ đã upload</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, checksum_sha256 FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-45e324704d314848bde1b0bbbae99fb6'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |                         checksum_sha256                          
------------------------------------------+---------------+--------------------+------------+------------------------------------------------------------------
 DMS-OBJ-45e324704d314848bde1b0bbbae99fb6 | INCOME_PROOF  | income-proof.pdf   |      13062 | 6d1b6bad8eabe447572aaed33cc1e7d485c6ec7d2bdd86b85b34db442b772176
(1 row)
```

- DMS-OBJ-45e324704d314848bde1b0bbbae99fb6: documentId trong response upload chứng từ ở Thời điểm 2

**Giải thích:**

- Simulator đóng vai DMS và đã nhận đúng file script upload.

</details>


### Thời điểm 3 · Nộp hồ sơ vay


X-Idempotency-Key giúp ứng dụng gửi lại request mà không tạo hồ sơ thứ hai.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 062c85da-a202-4852-a67b-3fb66feb65b7

{
  "productCode": "CONSUMER_CASH_LOAN_V1",
  "requestedAmount": 50000000,
  "termMonths": 24,
  "loanPurpose": "Sửa nhà",
  "settlementAccountId": "ACC-000001",
  "documents": [
    {
      "documentId": "DMS-OBJ-45e324704d314848bde1b0bbbae99fb6",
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
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "applicationStatus": "PENDING_EVALUATION",
    "submittedAt": "2026-12-08T07:44:46.643814Z"
  },
  "meta": {
    "correlationId": "ef5431d3-baef-49e7-8310-ce7627074f22",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ vừa nộp</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT a.id, a.customer_subject, a.cif_code, a.requested_amount, a.term_months, d.document_id FROM loan_application a JOIN loan_document_reference d ON d.loan_application_id = a.id WHERE a.id = '101081e1-faea-4ac3-b55e-9e6ba48dc2d1'"
```

**Kỳ vọng:**

```text
                  id                  | customer_subject  | cif_code  | requested_amount | term_months |               document_id                
--------------------------------------+-------------------+-----------+------------------+-------------+------------------------------------------
 101081e1-faea-4ac3-b55e-9e6ba48dc2d1 | customer-user-001 | CIF000001 |         50000000 |          24 | DMS-OBJ-45e324704d314848bde1b0bbbae99fb6
(1 row)
```

- DMS-OBJ-45e324704d314848bde1b0bbbae99fb6: documentId trong response upload chứng từ ở Thời điểm 2
- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3
- customer-user-001: claim sub trong token của khách hàng
- CIF000001: claim cifCode trong token của khách hàng

**Giải thích:**

- customer_subject và cif_code: request không gửi hai giá trị này, chúng lấy từ token.
- Hồ sơ lưu đúng số tiền, kỳ hạn và chứng từ đã gửi.

</details>


### Thời điểm 4 · Thẩm định tự động chạy nền


Worker trong Saga lần lượt kiểm tra AML (chống rửa tiền), CIC (thông tin tín dụng), eKYC (xác thực danh tính) và Rule Engine. Script chờ worker xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/101081e1-faea-4ac3-b55e-9e6ba48dc2d1
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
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

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- applicationStatus APPROVED, approvedAmount bằng requestedAmount: hồ sơ được duyệt đủ số tiền.
- contractSigned false: hợp đồng chưa ký.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "APPROVED",
    "contractSigned": false,
    "submittedAt": "2026-12-08T07:44:46.643814Z",
    "updatedAt": "2026-12-08T07:44:47.337352Z",
    "disbursementTransactionId": null
  },
  "meta": {
    "correlationId": "e691d0dd-f072-4204-bf6c-7475928ae090",
    "timestamp": "2026-12-08T07:44:47.584713Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 4</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '101081e1-faea-4ac3-b55e-9e6ba48dc2d1'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 101081e1-faea-4ac3-b55e-9e6ba48dc2d1 | APPROVED           |        50000000
(1 row)
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết luận của worker thẩm định</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT correlation_id, execution_status, last_outcome_category FROM underwriting_execution WHERE loan_application_id = '101081e1-faea-4ac3-b55e-9e6ba48dc2d1'"
```

**Kỳ vọng:**

```text
          correlation_id           | execution_status | last_outcome_category 
-----------------------------------+------------------+-----------------------
 <UUID Saga tạo cho lần thẩm định> | COMPLETED        | RULE_APPROVE
(1 row)
```

**Giải thích:**

- execution_status COMPLETED, RULE_APPROVE: worker đã chạy xong và Rule Engine duyệt hồ sơ.
- correlation_id: mã Saga tạo cho lần thẩm định, khác mã của request nộp hồ sơ.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi thẩm định</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '4f541633-92ef-4595-908e-52c41cf12667' ORDER BY recorded_at"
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

- Worker gọi đủ bốn bước theo thứ tự, mỗi bước một lần.

</details>


### Thời điểm 5 · Ký hợp đồng bằng OTP


Saga ở môi trường local chấp nhận một mã OTP test cố định thay vì gửi SMS thật. Báo cáo che mã này.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/101081e1-faea-4ac3-b55e-9e6ba48dc2d1/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "1.0",
  "otpCode": "******"
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "<thời điểm ký hợp đồng>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Hợp đồng phiên bản 1.0 được ký.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "2026-12-08T07:44:50.066067Z"
  },
  "meta": {
    "correlationId": "bfc2c3e0-6c71-4491-9ea0-529ef85f91ae",
    "timestamp": "2026-12-08T07:44:50.081907Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng vừa ký</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version, contract_signed_at FROM loan_application WHERE id = '101081e1-faea-4ac3-b55e-9e6ba48dc2d1'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version |   contract_signed_at    
--------------------------------------+-----------------+------------------+-------------------------
 101081e1-faea-4ac3-b55e-9e6ba48dc2d1 | t               | 1.0              | <thời điểm ký hợp đồng>
(1 row)
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- contract_signed t (true): Saga đã lưu chữ ký.

</details>


### Thời điểm 6 · Xác nhận giải ngân


Khách hàng xác nhận đúng số tiền được duyệt.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/101081e1-faea-4ac3-b55e-9e6ba48dc2d1/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 5f7c73ef-5994-4ae3-a9cd-e60434f50f68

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
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "disbursementTransactionId": "<UUID do Saga tạo cho giao dịch giải ngân>",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "<thời điểm Saga nhận yêu cầu>"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": false
  }
}
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- 202 Accepted: Saga đã lưu một giao dịch giải ngân và trả lời ngay. Việc chuyển tiền do worker làm sau đó.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "disbursementTransactionId": "a73fea48-7bff-4cc1-9049-7969be70e158",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:44:50.960832Z"
  },
  "meta": {
    "correlationId": "0172ead8-3773-4b0f-8b6c-49792bbaf155",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = 'a73fea48-7bff-4cc1-9049-7969be70e158'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 a73fea48-7bff-4cc1-9049-7969be70e158 | 101081e1-faea-4ac3-b55e-9e6ba48dc2d1 | 0172ead8-3773-4b0f-8b6c-49792bbaf155 | <UUID mã thao tác thu phí>
(1 row)
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3
- a73fea48-7bff-4cc1-9049-7969be70e158: disbursementTransactionId trong response BFF trả về ở Thời điểm 6
- 0172ead8-3773-4b0f-8b6c-49792bbaf155: meta.correlationId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.

</details>


### Thời điểm 7 · Chuyển tiền chạy nền


Worker thu phí giải ngân 100.000 VND, sau đó yêu cầu Core Banking chuyển tiền. Script chờ worker xong rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/101081e1-faea-4ac3-b55e-9e6ba48dc2d1
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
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
    "disbursementTransactionId": "a73fea48-7bff-4cc1-9049-7969be70e158"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3
- a73fea48-7bff-4cc1-9049-7969be70e158: disbursementTransactionId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- applicationStatus DISBURSED: tiền đã được chuyển.
- disbursementTransactionId trùng với mã BFF trả về lúc xác nhận.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "101081e1-faea-4ac3-b55e-9e6ba48dc2d1",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:44:46.643814Z",
    "updatedAt": "2026-12-08T07:44:51.622879Z",
    "disbursementTransactionId": "a73fea48-7bff-4cc1-9049-7969be70e158"
  },
  "meta": {
    "correlationId": "7c4f1633-65e4-44ee-959b-22f5fa514874",
    "timestamp": "2026-12-08T07:44:52.009755Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, approved_amount FROM loan_application WHERE id = '101081e1-faea-4ac3-b55e-9e6ba48dc2d1'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | approved_amount 
--------------------------------------+--------------------+-----------------
 101081e1-faea-4ac3-b55e-9e6ba48dc2d1 | DISBURSED          |        50000000
(1 row)
```

- 101081e1-faea-4ac3-b55e-9e6ba48dc2d1: loanApplicationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga lưu đúng trạng thái và số tiền được duyệt mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '0172ead8-3773-4b0f-8b6c-49792bbaf155' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  | result_status |            recorded_at            
-------------+---------------+-----------------------------------
 FEE_COLLECT | SUCCESS       | <thời điểm thu phí>
 CORE_POST   | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
(2 rows)
```

**Giải thích:**

- Thu phí trước, chuyển tiền sau, mỗi việc một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân đã hoàn tất</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, fee_transaction_ref, core_trace_no, core_reference_no FROM disbursement_transaction WHERE id = 'a73fea48-7bff-4cc1-9049-7969be70e158'"
```

**Kỳ vọng:**

```text
 execution_status | fee_transaction_ref |               core_trace_no                |        core_reference_no        
------------------+---------------------+--------------------------------------------+---------------------------------
 COMPLETED        | <mã giao dịch phí>  | <UUID mã tham chiếu Saga gửi Core Banking> | <mã giao dịch Core Banking cấp>
(1 row)
```

**Giải thích:**

- execution_status COMPLETED: Saga ghi hoàn tất, kèm mã của dịch vụ phí và của Core Banking.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch phía Core Banking</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount FROM simulator_core_transaction WHERE client_transaction_ref = '01d30f4b-9ac2-4941-ae51-00b1206bfd7f'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount 
--------------------------------------+-----------------------+--------------------+--------------------
 01d30f4b-9ac2-4941-ae51-00b1206bfd7f | CORE-e08959e168fd4d75 | BOOKED             |           50000000
(1 row)
```

- 01d30f4b-9ac2-4941-ae51-00b1206bfd7f: core_trace_no của giao dịch trong Saga ở Thời điểm 7
- CORE-e08959e168fd4d75: core_reference_no của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Core Banking có đúng một giao dịch mang mã tham chiếu Saga đã gửi, đúng số tiền được duyệt.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(hệ thống bên ngoài)
    Note over Script,Simulator: Thời điểm 1 · Đăng nhập và mở dashboard
    Note over Script: Đăng nhập qua Keycloak
    Script ->> BFF: Mở dashboard
    BFF ->> Simulator: CRM_GET
    Simulator -->> BFF: Lời chào
    BFF ->> Simulator: CORE_BALANCE_GET
    Simulator -->> BFF: Số dư
    BFF -->> Script: 200
    Note over Script,Simulator: Thời điểm 2 · Upload chứng từ thu nhập
    Script ->> BFF: Upload income-proof.pdf
    BFF ->> Simulator: Lưu chứng từ vào DMS
    Simulator -->> BFF: documentId
    BFF -->> Script: 201
    Note over Script,Simulator: Thời điểm 3 · Nộp hồ sơ vay
    Script ->> BFF: Nộp hồ sơ 50.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga -->> BFF: Đã nhận hồ sơ
    BFF -->> Script: 202, PENDING_EVALUATION
    Note over Script,Simulator: Thời điểm 4 · Thẩm định tự động chạy nền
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
    Note over Script,Simulator: Thời điểm 5 · Ký hợp đồng bằng OTP
    Script ->> BFF: Ký hợp đồng 1.0
    BFF ->> Saga: Ký hợp đồng
    Saga -->> BFF: Đã ký
    BFF -->> Script: 200
    Note over Script,Simulator: Thời điểm 6 · Xác nhận giải ngân
    Script ->> BFF: Giải ngân 50.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Note over Script,Simulator: Thời điểm 7 · Chuyển tiền chạy nền
    Saga ->> Simulator: Thu phí
    Simulator -->> Saga: Thu phí thành công
    Saga ->> Simulator: Lệnh chuyển tiền
    Simulator -->> Saga: Đã chuyển
    Script ->> BFF: Đọc hồ sơ
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSED
    BFF -->> Script: 200, DISBURSED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- BFF xác định khách hàng từ token (subject và mã CIF).
  - Bằng chứng: xác minh hồ sơ vừa nộp ở Thời điểm 3.
- Nộp hồ sơ và xác nhận giải ngân trả 202 ngay, việc xử lý chạy ở nền.
  - Bằng chứng: response ở Thời điểm 3 và 6.
- Thẩm định lần lượt qua AML, CIC, eKYC và Rule Engine, hồ sơ APPROVED.
  - Bằng chứng: response và các xác minh ở Thời điểm 4.
- Khách hàng ký hợp đồng bằng OTP trước khi giải ngân.
  - Bằng chứng: response và xác minh hợp đồng ở Thời điểm 5.
- Giải ngân thu phí trước, chuyển tiền sau, đúng một lần; hồ sơ DISBURSED.
  - Bằng chứng: response và các xác minh ở Thời điểm 7.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

