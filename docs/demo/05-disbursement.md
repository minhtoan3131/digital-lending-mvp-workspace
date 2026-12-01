# Demo giải ngân khoản vay: kiểm tra điều kiện, thu phí trước, chuyển tiền sau

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng có hồ sơ vay 50.000.000 VND đã được duyệt và yêu cầu giải ngân.
- Saga nhận yêu cầu rồi để worker chạy nền thu phí giải ngân 100.000 VND qua dịch vụ phí, sau đó yêu cầu Core Banking chuyển tiền.
- Ứng dụng có thể gửi sai dữ liệu hoặc gửi lại yêu cầu.
- Dịch vụ phí có thể từ chối thu phí, hoặc tạm thời không hoạt động.


**Xử lý sai thường gặp**

- Giải ngân khi hợp đồng chưa ký, hoặc chuyển đúng số tiền ứng dụng gửi lên.
  - Có thể cho vay khi chưa có hợp đồng, hoặc chuyển nhiều hơn số được duyệt.
- Gửi lại yêu cầu tạo ra giao dịch giải ngân thứ hai.
  - Khách hàng nhận tiền hai lần.
- Chuyển tiền trước hoặc song song với việc thu phí.
  - Phí không thu được thì tiền đã chuyển.
- Coi dịch vụ phí tạm lỗi là thất bại, hoặc thử lại bằng mã thao tác mới.
  - Khách hàng bị từ chối oan, hoặc bị thu phí hai lần.


**Xử lý đúng (kỳ vọng)**

- Chưa ký hợp đồng hoặc sai số tiền: 409, không tạo giao dịch giải ngân, ghi audit bảo mật.
- Gửi lại đúng yêu cầu: trả giao dịch đã tạo, không tạo giao dịch thứ hai.
- Bình thường: thu phí trước, chuyển tiền sau, mỗi việc một lần; hồ sơ DISBURSED.
- Phí bị từ chối: hồ sơ DISBURSEMENT_FAILED, Core Banking không bị gọi.
- Dịch vụ phí tạm lỗi: không đánh dấu thất bại; thử lại bằng cùng mã thao tác phí, chỉ thu phí một lần rồi mới chuyển tiền.


**Tổng quan cách làm của script**

1. Chuẩn bị ba hồ sơ được duyệt: hồ sơ A chưa ký hợp đồng, hồ sơ B và C đã ký.
2. Thời điểm 1 và 2: xác nhận giải ngân hồ sơ A khi chưa ký, rồi khi đã ký nhưng gửi sai số tiền.
3. Thời điểm 3 và 4: xác nhận đúng số tiền, rồi gửi lại đúng request đó.
4. Thời điểm 5: chờ worker giải ngân hồ sơ A.
5. Thời điểm 6: bật lỗi giả lập FEE_DECLINED và giải ngân hồ sơ B.
6. Thời điểm 7 và 8: bật lỗi giả lập FEE_UNAVAILABLE và giải ngân hồ sơ C, rồi cho dịch vụ phí hoạt động lại.
7. Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


Script đọc tài khoản nhận tiền từ dashboard, upload một chứng từ thu nhập, nộp ba hồ sơ và ký hợp đồng cho hồ sơ B và C (không in request).


<details>
<summary><b>Hướng dẫn xác minh: chứng từ đã upload ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-53e6a55d84a54fa3b8f113e3eb61c014'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-53e6a55d84a54fa3b8f113e3eb61c014 | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-53e6a55d84a54fa3b8f113e3eb61c014: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ A sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = '71af22b2-b30a-4923-a4d3-7b066e5b381e'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 71af22b2-b30a-4923-a4d3-7b066e5b381e |         50000000 |        50000000
(1 row)
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ B sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = '28be1151-9bac-4ac7-a9e4-125148f1c0f1'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 28be1151-9bac-4ac7-a9e4-125148f1c0f1 |         50000000 |        50000000
(1 row)
```

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ C sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = 'a2ef980d-d134-448d-b972-fa46e1b4dd5a'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 a2ef980d-d134-448d-b972-fa46e1b4dd5a |         50000000 |        50000000
(1 row)
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng của hồ sơ B</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = '28be1151-9bac-4ac7-a9e4-125148f1c0f1'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 28be1151-9bac-4ac7-a9e4-125148f1c0f1 | t               | 1.0
(1 row)
```

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng của hồ sơ C</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = 'a2ef980d-d134-448d-b972-fa46e1b4dd5a'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 a2ef980d-d134-448d-b972-fa46e1b4dd5a | t               | 1.0
(1 row)
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>


### Thời điểm 1 · Xác nhận giải ngân khi chưa ký hợp đồng


Script gửi yêu cầu giải ngân hồ sơ A, đúng số tiền được duyệt.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/71af22b2-b30a-4923-a4d3-7b066e5b381e/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 16473df6-0f71-4891-95f3-0fe4f553afd7

{
  "approvedAmount": 50000000
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "APPLICATION_STATE_CONFLICT",
    "message": "The application is not in a valid state for this operation.",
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

- 409: hồ sơ chưa đủ điều kiện giải ngân vì hợp đồng chưa ký.

**Thực tế:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "APPLICATION_STATE_CONFLICT",
    "message": "The application is not in a valid state for this operation.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "31b71129-a5ce-4327-9019-fee337091153",
    "timestamp": "2026-12-01T03:51:24.608939Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hồ sơ sau request giải ngân khi chưa ký</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.action, e.reason_code, COALESCE(a.contract_signed_at <= '2026-12-01T03:51:24.608939Z', false) AS signed_by_then, (SELECT count(*) FROM disbursement_transaction d WHERE d.loan_application_id = a.id AND d.created_at <= '2026-12-01T03:51:24.608939Z') AS tickets_by_then FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = '31b71129-a5ce-4327-9019-fee337091153'"
```

**Kỳ vọng:**

```text
            event_type            |        action        |     reason_code     | signed_by_then | tickets_by_then 
----------------------------------+----------------------+---------------------+----------------+-----------------
 APPLICATION_STATE_GUARD_REJECTED | CONFIRM_DISBURSEMENT | CONTRACT_NOT_SIGNED | f              |               0
(1 row)
```

**Giải thích:**

- Saga ghi audit với lý do CONTRACT_NOT_SIGNED.
- signed_by_then f: lúc đó hợp đồng chưa ký.
- tickets_by_then 0: tính đến lúc BFF trả lời, Saga không tạo giao dịch giải ngân nào cho hồ sơ.

</details>


### Thời điểm 2 · Xác nhận sai số tiền được duyệt


Script ký hợp đồng hồ sơ A (không in request), rồi gửi yêu cầu giải ngân 80.000.000 VND thay vì 50.000.000 VND.


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng của hồ sơ A</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = '71af22b2-b30a-4923-a4d3-7b066e5b381e'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 71af22b2-b30a-4923-a4d3-7b066e5b381e | t               | 1.0
(1 row)
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/71af22b2-b30a-4923-a4d3-7b066e5b381e/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 013b2477-34ee-4089-9927-346eae1250a9

{
  "approvedAmount": 80000000
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "DISBURSEMENT_CONFIRMATION_INVALID",
    "message": "The disbursement confirmation is not valid.",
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

- 409: số tiền gửi lên không khớp số tiền được duyệt lưu trong Saga. Saga không dùng số tiền của ứng dụng để chuyển.

**Thực tế:**

```http
HTTP 409 Conflict

{
  "error": {
    "code": "DISBURSEMENT_CONFIRMATION_INVALID",
    "message": "The disbursement confirmation is not valid.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "544b5fc4-239f-46ed-8b33-b6fcbbc4c3a0",
    "timestamp": "2026-12-01T03:51:26.409040Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hồ sơ sau request giải ngân sai số tiền</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.action, e.reason_code, COALESCE(a.contract_signed_at <= '2026-12-01T03:51:26.409040Z', false) AS signed_by_then, (SELECT count(*) FROM disbursement_transaction d WHERE d.loan_application_id = a.id AND d.created_at <= '2026-12-01T03:51:26.409040Z') AS tickets_by_then FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = '544b5fc4-239f-46ed-8b33-b6fcbbc4c3a0'"
```

**Kỳ vọng:**

```text
        event_type         |        action        |       reason_code        | signed_by_then | tickets_by_then 
---------------------------+----------------------+--------------------------+----------------+-----------------
 APPROVED_AMOUNT_TAMPERING | CONFIRM_DISBURSEMENT | APPROVED_AMOUNT_MISMATCH | t              |               0
(1 row)
```

**Giải thích:**

- Saga ghi audit APPROVED_AMOUNT_TAMPERING: gửi sai số tiền bị coi là dữ liệu bị sửa.
- tickets_by_then 0: tính đến lúc BFF trả lời, Saga không tạo giao dịch giải ngân nào cho hồ sơ.

</details>


### Thời điểm 3 · Xác nhận đúng số tiền

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/71af22b2-b30a-4923-a4d3-7b066e5b381e/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 583fff16-68bc-45a1-86c3-8a7f8bbf6645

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
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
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

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
    "disbursementTransactionId": "56077ada-9909-49b2-a77e-5de1d9c5d082",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-01T03:51:27.222828Z"
  },
  "meta": {
    "correlationId": "95569f94-1696-419c-97be-c1a6a5b7d118",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '56077ada-9909-49b2-a77e-5de1d9c5d082'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 56077ada-9909-49b2-a77e-5de1d9c5d082 | 71af22b2-b30a-4923-a4d3-7b066e5b381e | 95569f94-1696-419c-97be-c1a6a5b7d118 | <UUID mã thao tác thu phí>
(1 row)
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A
- 56077ada-9909-49b2-a77e-5de1d9c5d082: disbursementTransactionId trong response BFF trả về ở Thời điểm 3
- 95569f94-1696-419c-97be-c1a6a5b7d118: meta.correlationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
- fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.

</details>


### Thời điểm 4 · Gửi lại đúng request giải ngân


Ứng dụng không nhận được response nên gửi lại, cùng X-Idempotency-Key và cùng nội dung.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/71af22b2-b30a-4923-a4d3-7b066e5b381e/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 583fff16-68bc-45a1-86c3-8a7f8bbf6645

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
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
    "disbursementTransactionId": "56077ada-9909-49b2-a77e-5de1d9c5d082",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-01T03:51:27.222828Z"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": true
  }
}
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A
- 56077ada-9909-49b2-a77e-5de1d9c5d082: disbursementTransactionId trong response BFF trả về ở Thời điểm 3
- 2026-12-01T03:51:27.222828Z: acceptedAt trong response ở Thời điểm 3

**Giải thích:**

- Cùng disbursementTransactionId và acceptedAt: Saga trả lại câu trả lời đã lưu.
- idempotencyReplayed true: đây là kết quả của lần gửi trước.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
    "disbursementTransactionId": "56077ada-9909-49b2-a77e-5de1d9c5d082",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-01T03:51:27.222828Z"
  },
  "meta": {
    "correlationId": "3b231ed8-b9f4-4251-a643-c46d1d90b93f",
    "idempotencyReplayed": true
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: số giao dịch sau khi gửi lại request</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT (SELECT count(*) FROM disbursement_transaction WHERE loan_application_id = '71af22b2-b30a-4923-a4d3-7b066e5b381e') AS tickets, (SELECT count(*) FROM idempotency_record WHERE operation_type = 'CONFIRM_DISBURSEMENT' AND idempotency_key = '583fff16-68bc-45a1-86c3-8a7f8bbf6645') AS key_records"
```

**Kỳ vọng:**

```text
 tickets | key_records 
---------+-------------
       1 |           1
(1 row)
```

**Giải thích:**

- tickets 1: hồ sơ A chỉ có một giao dịch giải ngân.
- key_records 1: key này chỉ được lưu một lần.

</details>


### Thời điểm 5 · Worker thu phí rồi chuyển tiền


Script chờ worker giải ngân xong hồ sơ A rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/71af22b2-b30a-4923-a4d3-7b066e5b381e
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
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
    "disbursementTransactionId": "56077ada-9909-49b2-a77e-5de1d9c5d082"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A
- 56077ada-9909-49b2-a77e-5de1d9c5d082: disbursementTransactionId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- applicationStatus DISBURSED: tiền đã được chuyển.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "71af22b2-b30a-4923-a4d3-7b066e5b381e",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-01T03:51:19.997496Z",
    "updatedAt": "2026-12-01T03:51:27.748997Z",
    "disbursementTransactionId": "56077ada-9909-49b2-a77e-5de1d9c5d082"
  },
  "meta": {
    "correlationId": "f22654f8-04f9-4149-9f54-2477d01f2d46",
    "timestamp": "2026-12-01T03:51:29.237204Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = '71af22b2-b30a-4923-a4d3-7b066e5b381e'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 71af22b2-b30a-4923-a4d3-7b066e5b381e | DISBURSED          | <thời điểm cập nhật hồ sơ>
(1 row)
```

- 71af22b2-b30a-4923-a4d3-7b066e5b381e: loanApplicationId của hồ sơ A

**Giải thích:**

- application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '95569f94-1696-419c-97be-c1a6a5b7d118' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id              | result_status |            recorded_at            
-------------+---------------------------------------+---------------+-----------------------------------
 FEE_COLLECT | 3a62a505-2491-4720-9d6a-deba402f1d05  | SUCCESS       | <thời điểm thu phí>
 CORE_POST   | <UUID mã tham chiếu lệnh chuyển tiền> | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
(2 rows)
```

- 3a62a505-2491-4720-9d6a-deba402f1d05: fee_operation_id của giao dịch trong Saga ở Thời điểm 3

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
- Thu phí trước, chuyển tiền sau, mỗi việc một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = '71af22b2-b30a-4923-a4d3-7b066e5b381e'"
```

**Kỳ vọng:**

```text
           fee_operation_id           |  outcome  |         transaction_reference         | fee_amount | currency 
--------------------------------------+-----------+---------------------------------------+------------+----------
 3a62a505-2491-4720-9d6a-deba402f1d05 | COLLECTED | <mã giao dịch phí do dịch vụ phí cấp> |     100000 | VND
(1 row)
```

- 3a62a505-2491-4720-9d6a-deba402f1d05: fee_operation_id của giao dịch trong Saga ở Thời điểm 3

**Giải thích:**

- Dịch vụ phí đã thu đúng 100.000 VND, một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân đã hoàn tất ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '56077ada-9909-49b2-a77e-5de1d9c5d082'"
```

**Kỳ vọng:**

```text
 execution_status | attempt_count |         fee_transaction_ref          |               core_trace_no                |        core_reference_no        | failure_reason 
------------------+---------------+--------------------------------------+--------------------------------------------+---------------------------------+----------------
 COMPLETED        |             2 | eec7b207-f405-47ea-8b40-33763f2270d6 | <UUID mã tham chiếu Saga gửi Core Banking> | <mã giao dịch Core Banking cấp> | 
(1 row)
```

- eec7b207-f405-47ea-8b40-33763f2270d6: transaction_reference phía dịch vụ phí ở Thời điểm 5

**Giải thích:**

- execution_status COMPLETED: Saga ghi hoàn tất sau khi Core Banking đã chuyển tiền.
- attempt_count 2: một lượt worker thu phí, một lượt chuyển tiền.
- fee_transaction_ref khớp mã giao dịch của dịch vụ phí.
- failure_reason trống: không có lỗi cuối cùng.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch phía Core Banking ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount FROM simulator_core_transaction WHERE client_transaction_ref = '9f45d000-60c1-43fd-9fe7-e513e1416eb8'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount 
--------------------------------------+-----------------------+--------------------+--------------------
 9f45d000-60c1-43fd-9fe7-e513e1416eb8 | CORE-66edda3a626144b9 | BOOKED             |           50000000
(1 row)
```

- 9f45d000-60c1-43fd-9fe7-e513e1416eb8: core_trace_no của giao dịch trong Saga ở Thời điểm 5
- CORE-66edda3a626144b9: core_reference_no của giao dịch trong Saga ở Thời điểm 5

**Giải thích:**

- Core Banking có đúng một giao dịch mang mã tham chiếu Saga đã gửi.
- transaction_status BOOKED: tiền đã chuyển, đúng số tiền được duyệt. Phí không bị trừ vào số tiền chuyển.

</details>


### Thời điểm 6 · Dịch vụ phí từ chối thu phí


Script bật lỗi giả lập FEE_DECLINED trên Simulator. Lúc này dịch vụ phí trả lời rõ ràng là không thu được phí.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile |             updated_at             
----------------+------------------------------------
 FEE_DECLINED   | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên FEE_DECLINED có hiệu lực ngay.

</details>


Script gửi yêu cầu giải ngân hồ sơ B.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/28be1151-9bac-4ac7-a9e4-125148f1c0f1/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 35648786-f6a4-4e91-b571-055b57716ae2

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
    "loanApplicationId": "28be1151-9bac-4ac7-a9e4-125148f1c0f1",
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

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "28be1151-9bac-4ac7-a9e4-125148f1c0f1",
    "disbursementTransactionId": "96b960e0-666c-406e-94c2-224b9f1bbd03",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-01T03:51:34.103518Z"
  },
  "meta": {
    "correlationId": "4d81c8ff-788f-460d-a30b-067f4a5c00d9",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '96b960e0-666c-406e-94c2-224b9f1bbd03'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 96b960e0-666c-406e-94c2-224b9f1bbd03 | 28be1151-9bac-4ac7-a9e4-125148f1c0f1 | 4d81c8ff-788f-460d-a30b-067f4a5c00d9 | <UUID mã thao tác thu phí>
(1 row)
```

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B
- 96b960e0-666c-406e-94c2-224b9f1bbd03: disbursementTransactionId trong response BFF trả về ở Thời điểm 6
- 4d81c8ff-788f-460d-a30b-067f4a5c00d9: meta.correlationId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
- fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.

</details>


Script chờ worker xử lý rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/28be1151-9bac-4ac7-a9e4-125148f1c0f1
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "28be1151-9bac-4ac7-a9e4-125148f1c0f1",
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
    "disbursementTransactionId": "96b960e0-666c-406e-94c2-224b9f1bbd03"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B
- 96b960e0-666c-406e-94c2-224b9f1bbd03: disbursementTransactionId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- applicationStatus DISBURSEMENT_FAILED: kết quả thu phí là chắc chắn, nên Saga dừng giao dịch.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "28be1151-9bac-4ac7-a9e4-125148f1c0f1",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSEMENT_FAILED",
    "contractSigned": true,
    "submittedAt": "2026-12-01T03:51:21.130593Z",
    "updatedAt": "2026-12-01T03:51:34.358715Z",
    "disbursementTransactionId": "96b960e0-666c-406e-94c2-224b9f1bbd03"
  },
  "meta": {
    "correlationId": "67943d96-20c4-4341-97ae-380b71d74606",
    "timestamp": "2026-12-01T03:51:35.232544Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = '28be1151-9bac-4ac7-a9e4-125148f1c0f1'"
```

**Kỳ vọng:**

```text
                  id                  | application_status  |         updated_at         
--------------------------------------+---------------------+----------------------------
 28be1151-9bac-4ac7-a9e4-125148f1c0f1 | DISBURSEMENT_FAILED | <thời điểm cập nhật hồ sơ>
(1 row)
```

- 28be1151-9bac-4ac7-a9e4-125148f1c0f1: loanApplicationId của hồ sơ B

**Giải thích:**

- application_status DISBURSEMENT_FAILED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '4d81c8ff-788f-460d-a30b-067f4a5c00d9' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id             |   result_status   |     recorded_at     
-------------+--------------------------------------+-------------------+---------------------
 FEE_COLLECT | c7148d68-b75b-4f8b-8efb-42a05b972720 | BUSINESS_REJECTED | <thời điểm thu phí>
(1 row)
```

- c7148d68-b75b-4f8b-8efb-42a05b972720: fee_operation_id của giao dịch trong Saga ở Thời điểm 6

**Giải thích:**

- Chỉ có một dòng FEE_COLLECT và không có CORE_POST: phí chưa thu được thì Core Banking không bị gọi.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = '28be1151-9bac-4ac7-a9e4-125148f1c0f1'"
```

**Kỳ vọng:**

```text
           fee_operation_id           | outcome  | transaction_reference | fee_amount | currency 
--------------------------------------+----------+-----------------------+------------+----------
 c7148d68-b75b-4f8b-8efb-42a05b972720 | DECLINED |                       |     100000 | VND
(1 row)
```

- c7148d68-b75b-4f8b-8efb-42a05b972720: fee_operation_id của giao dịch trong Saga ở Thời điểm 6

**Giải thích:**

- outcome DECLINED, transaction_reference trống: không có tiền phí nào được thu.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân thất bại ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '96b960e0-666c-406e-94c2-224b9f1bbd03'"
```

**Kỳ vọng:**

```text
 execution_status | attempt_count | fee_transaction_ref | core_trace_no | core_reference_no |          failure_reason           
------------------+---------------+---------------------+---------------+-------------------+-----------------------------------
 FAILED           |             1 |                     |               |                   | FEE_COLLECTION_DEFINITIVE_FAILURE
(1 row)
```

**Giải thích:**

- execution_status FAILED, failure_reason FEE_COLLECTION_DEFINITIVE_FAILURE: giao dịch dừng vì phí bị từ chối.
- core_trace_no trống: Saga chưa từng chuẩn bị lệnh chuyển tiền.

</details>


### Thời điểm 7 · Dịch vụ phí tạm thời không hoạt động


Script bật lỗi giả lập FEE_UNAVAILABLE trên Simulator. Lúc này dịch vụ phí báo lỗi kỹ thuật tạm thời.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile  |             updated_at             
-----------------+------------------------------------
 FEE_UNAVAILABLE | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên FEE_UNAVAILABLE có hiệu lực ngay.

</details>


Script gửi yêu cầu giải ngân hồ sơ C.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/a2ef980d-d134-448d-b972-fa46e1b4dd5a/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 953938fc-9513-457e-bbb4-7216348520ea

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
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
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

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
    "disbursementTransactionId": "8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-01T03:51:39.758946Z"
  },
  "meta": {
    "correlationId": "fc4ab09b-5037-459a-ba38-1cf4525a3f7b",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b | a2ef980d-d134-448d-b972-fa46e1b4dd5a | fc4ab09b-5037-459a-ba38-1cf4525a3f7b | <UUID mã thao tác thu phí>
(1 row)
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C
- 8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b: disbursementTransactionId trong response BFF trả về ở Thời điểm 7
- fc4ab09b-5037-459a-ba38-1cf4525a3f7b: meta.correlationId trong response BFF trả về ở Thời điểm 7

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
- fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.

</details>


Script chờ worker gọi dịch vụ phí lần đầu.


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân trong lúc dịch vụ phí lỗi</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, fee_transaction_ref, core_trace_no, failure_reason FROM disbursement_transaction WHERE id = '8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b'"
```

**Kỳ vọng:**

```text
 execution_status | fee_transaction_ref | core_trace_no | failure_reason 
------------------+---------------------+---------------+----------------
 INIT             |                     |               | 
(1 row)
```

**Giải thích:**

- execution_status INIT, failure_reason trống: lỗi tạm thời không phải kết quả chắc chắn, nên Saga không đánh dấu thất bại.
- Saga sẽ thử lại sau khi hết thời gian giữ việc (lease, 15 giây ở môi trường local).

</details>

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/a2ef980d-d134-448d-b972-fa46e1b4dd5a
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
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
    "disbursementTransactionId": "8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C
- 8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b: disbursementTransactionId trong response BFF trả về ở Thời điểm 7

**Giải thích:**

- applicationStatus DISBURSING: khách hàng thấy hồ sơ vẫn đang giải ngân.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSING",
    "contractSigned": true,
    "submittedAt": "2026-12-01T03:51:22.250491Z",
    "updatedAt": "2026-12-01T03:51:39.758946Z",
    "disbursementTransactionId": "8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b"
  },
  "meta": {
    "correlationId": "ff68e60e-e019-4d32-9e7a-457e0bcd70b0",
    "timestamp": "2026-12-01T03:51:42.363572Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'a2ef980d-d134-448d-b972-fa46e1b4dd5a'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 a2ef980d-d134-448d-b972-fa46e1b4dd5a | DISBURSING         | <thời điểm cập nhật hồ sơ>
(1 row)
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C

**Giải thích:**

- application_status DISBURSING: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'fc4ab09b-5037-459a-ba38-1cf4525a3f7b' ORDER BY recorded_at LIMIT 1"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id             | result_status |         recorded_at         
-------------+--------------------------------------+---------------+-----------------------------
 FEE_COLLECT | 18ae949b-8426-4f91-9b16-c97c01b17a1d | UNAVAILABLE   | <thời điểm thu phí lần đầu>
(1 row)
```

- 18ae949b-8426-4f91-9b16-c97c01b17a1d: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Câu truy vấn chỉ lấy lệnh đầu tiên: dịch vụ phí nhận lệnh nhưng báo UNAVAILABLE.

</details>


### Thời điểm 8 · Dịch vụ phí hoạt động lại: worker tự thử lại


Dịch vụ phí hoạt động bình thường. Script không gửi thêm request nào, chỉ chờ worker thử lại.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/a2ef980d-d134-448d-b972-fa46e1b4dd5a
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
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
    "disbursementTransactionId": "8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C
- 8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b: disbursementTransactionId trong response BFF trả về ở Thời điểm 7

**Giải thích:**

- applicationStatus DISBURSED: giải ngân hoàn tất mà khách hàng không phải làm lại.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "a2ef980d-d134-448d-b972-fa46e1b4dd5a",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-01T03:51:22.250491Z",
    "updatedAt": "2026-12-01T03:51:55.336998Z",
    "disbursementTransactionId": "8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b"
  },
  "meta": {
    "correlationId": "df6fb6fe-6e92-462e-b9ff-aa3ae3f75740",
    "timestamp": "2026-12-01T03:51:55.682607Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'a2ef980d-d134-448d-b972-fa46e1b4dd5a'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 a2ef980d-d134-448d-b972-fa46e1b4dd5a | DISBURSED          | <thời điểm cập nhật hồ sơ>
(1 row)
```

- a2ef980d-d134-448d-b972-fa46e1b4dd5a: loanApplicationId của hồ sơ C

**Giải thích:**

- application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'fc4ab09b-5037-459a-ba38-1cf4525a3f7b' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id              | result_status |            recorded_at            
-------------+---------------------------------------+---------------+-----------------------------------
 FEE_COLLECT | 18ae949b-8426-4f91-9b16-c97c01b17a1d  | UNAVAILABLE   | <thời điểm thu phí lần đầu>
 FEE_COLLECT | 18ae949b-8426-4f91-9b16-c97c01b17a1d  | SUCCESS       | <thời điểm thu phí lần hai>
 CORE_POST   | <UUID mã tham chiếu lệnh chuyển tiền> | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
(3 rows)
```

- 18ae949b-8426-4f91-9b16-c97c01b17a1d: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Hai lệnh FEE_COLLECT cùng operation_id: lần thử lại dùng đúng mã thao tác phí cũ, nên dịch vụ phí nhận ra đây là cùng một lần thu.
- recorded_at của hai lệnh cách nhau khoảng 15 giây, bằng thời gian lease.
- CORE_POST chỉ xuất hiện sau khi thu phí thành công.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = 'a2ef980d-d134-448d-b972-fa46e1b4dd5a'"
```

**Kỳ vọng:**

```text
           fee_operation_id           |  outcome  |         transaction_reference         | fee_amount | currency 
--------------------------------------+-----------+---------------------------------------+------------+----------
 18ae949b-8426-4f91-9b16-c97c01b17a1d | COLLECTED | <mã giao dịch phí do dịch vụ phí cấp> |     100000 | VND
(1 row)
```

- 18ae949b-8426-4f91-9b16-c97c01b17a1d: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Chỉ có một kết quả thu phí cho hồ sơ C: phí được thu một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân đã hoàn tất ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '8aa6ca5e-8bc4-4688-9b67-2b2fcd73844b'"
```

**Kỳ vọng:**

```text
 execution_status | attempt_count |         fee_transaction_ref          |               core_trace_no                |        core_reference_no        | failure_reason 
------------------+---------------+--------------------------------------+--------------------------------------------+---------------------------------+----------------
 COMPLETED        |             3 | 2a2b29c7-ae01-464e-a3a6-3d4f56cbcbaf | <UUID mã tham chiếu Saga gửi Core Banking> | <mã giao dịch Core Banking cấp> | 
(1 row)
```

- 2a2b29c7-ae01-464e-a3a6-3d4f56cbcbaf: transaction_reference phía dịch vụ phí ở Thời điểm 8

**Giải thích:**

- execution_status COMPLETED: Saga ghi hoàn tất sau khi Core Banking đã chuyển tiền.
- attempt_count 3: một lượt thu phí lỗi, một lượt thu phí thành công, một lượt chuyển tiền.
- fee_transaction_ref khớp mã giao dịch của dịch vụ phí.
- failure_reason trống: không có lỗi cuối cùng.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch phía Core Banking ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount FROM simulator_core_transaction WHERE client_transaction_ref = '56129320-e620-4399-8d6e-6771d9a3370d'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount 
--------------------------------------+-----------------------+--------------------+--------------------
 56129320-e620-4399-8d6e-6771d9a3370d | CORE-17a04258bd1c4e58 | BOOKED             |           50000000
(1 row)
```

- 56129320-e620-4399-8d6e-6771d9a3370d: core_trace_no của giao dịch trong Saga ở Thời điểm 8
- CORE-17a04258bd1c4e58: core_reference_no của giao dịch trong Saga ở Thời điểm 8

**Giải thích:**

- Core Banking có đúng một giao dịch mang mã tham chiếu Saga đã gửi.
- transaction_status BOOKED: tiền đã chuyển, đúng số tiền được duyệt. Phí không bị trừ vào số tiền chuyển.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(thu phí, Core Banking)
    Note over Script,Simulator: Chuẩn bị
    Note over Script,Saga: Ba hồ sơ 50.000.000 VND được duyệt; hồ sơ B và C đã ký hợp đồng
    Note over Script,Simulator: Thời điểm 1 · Xác nhận giải ngân khi chưa ký hợp đồng
    Script ->> BFF: Giải ngân hồ sơ A
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Note over Saga: Ghi audit CONTRACT_NOT_SIGNED
    Saga -->> BFF: Sai trạng thái
    BFF -->> Script: 409
    Note over Script,Simulator: Thời điểm 2 · Xác nhận sai số tiền được duyệt
    Note over Script,Saga: Ký hợp đồng hồ sơ A
    Script ->> BFF: Giải ngân 80.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Note over Saga: Ghi audit APPROVED_AMOUNT_TAMPERING
    Saga -->> BFF: Xác nhận không hợp lệ
    BFF -->> Script: 409
    Note over Script,Simulator: Thời điểm 3 · Xác nhận đúng số tiền
    Script ->> BFF: Giải ngân 50.000.000 VND
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Note over Script,Simulator: Thời điểm 4 · Gửi lại đúng request giải ngân
    Script ->> BFF: Gửi lại, cùng key
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Kết quả đã lưu
    BFF -->> Script: 202, idempotencyReplayed true
    Note over Script,Simulator: Thời điểm 5 · Worker thu phí rồi chuyển tiền
    Saga ->> Simulator: Thu phí 100.000 VND
    Simulator -->> Saga: Thu phí thành công
    Saga ->> Simulator: Lệnh chuyển tiền
    Simulator -->> Saga: Đã chuyển
    Script ->> BFF: Đọc hồ sơ A
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSED
    BFF -->> Script: 200, DISBURSED
    Note over Script,Simulator: Thời điểm 6 · Dịch vụ phí từ chối thu phí
    Script ->> Simulator: Bật lỗi giả lập FEE_DECLINED
    Script ->> BFF: Giải ngân hồ sơ B
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Saga ->> Simulator: Thu phí
    Simulator -->> Saga: Từ chối
    Note over Saga: Ghi FAILED, không gọi Core Banking
    Script ->> BFF: Đọc hồ sơ B
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSEMENT_FAILED
    BFF -->> Script: 200, DISBURSEMENT_FAILED
    Note over Script,Simulator: Thời điểm 7 · Dịch vụ phí tạm thời không hoạt động
    Script ->> Simulator: Bật lỗi giả lập FEE_UNAVAILABLE
    Script ->> BFF: Giải ngân hồ sơ C
    BFF ->> Saga: Chuyển yêu cầu giải ngân
    Saga -->> BFF: Đã nhận yêu cầu
    BFF -->> Script: 202, DISBURSING
    Saga ->> Simulator: Thu phí
    Simulator -->> Saga: Không hoạt động
    Note over Saga: Giữ INIT, chờ hết lease
    Script ->> BFF: Đọc hồ sơ C
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSING
    BFF -->> Script: 200, DISBURSING
    Note over Script,Simulator: Thời điểm 8 · Dịch vụ phí hoạt động lại: worker tự thử lại
    Saga ->> Simulator: Thu phí, cùng fee_operation_id
    Simulator -->> Saga: Thu phí thành công
    Saga ->> Simulator: Lệnh chuyển tiền
    Simulator -->> Saga: Đã chuyển
    Script ->> BFF: Đọc hồ sơ C
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: DISBURSED
    BFF -->> Script: 200, DISBURSED
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Chưa ký hợp đồng hoặc sai số tiền: 409, không tạo giao dịch giải ngân, ghi audit bảo mật.
  - Bằng chứng: response và xác minh ở Thời điểm 1 và 2.
- Gửi lại đúng yêu cầu: trả giao dịch đã tạo, không tạo giao dịch thứ hai.
  - Bằng chứng: response và xác minh số giao dịch ở Thời điểm 4.
- Bình thường: thu phí trước, chuyển tiền sau, mỗi việc một lần; hồ sơ DISBURSED.
  - Bằng chứng: response và các xác minh ở Thời điểm 5.
- Phí bị từ chối: hồ sơ DISBURSEMENT_FAILED, Core Banking không bị gọi.
  - Bằng chứng: response và xác minh nhật ký của Simulator ở Thời điểm 6.
- Dịch vụ phí tạm lỗi: không đánh dấu thất bại; thử lại bằng cùng mã thao tác phí, chỉ thu phí một lần rồi mới chuyển tiền.
  - Bằng chứng: xác minh ở Thời điểm 7 và 8.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

