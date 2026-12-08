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

**Tài liệu highlight Idempotency:** [docs/highlights/idempotency.md](../../docs/highlights/idempotency.md)

**Tài liệu highlight Bảo mật và audit:** [docs/highlights/security-audit.md](../../docs/highlights/security-audit.md)

**Tài liệu highlight Kiểm thử bằng lỗi có chủ đích:** [docs/highlights/fault-injection.md](../../docs/highlights/fault-injection.md)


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
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-0465d11f7fae4ed48a1c1aefb4fdb1a3'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-0465d11f7fae4ed48a1c1aefb4fdb1a3 | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-0465d11f7fae4ed48a1c1aefb4fdb1a3: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ A sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = '596f3a03-89c3-4019-9571-2651e7c48214'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 596f3a03-89c3-4019-9571-2651e7c48214 |         50000000 |        50000000
(1 row)
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ B sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = 'ab0c2a67-08d4-4936-b67f-80a8baff6f0e'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 ab0c2a67-08d4-4936-b67f-80a8baff6f0e |         50000000 |        50000000
(1 row)
```

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ C sau khi được duyệt</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, requested_amount, approved_amount FROM loan_application WHERE id = 'd2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2'"
```

**Kỳ vọng:**

```text
                  id                  | requested_amount | approved_amount 
--------------------------------------+------------------+-----------------
 d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2 |         50000000 |        50000000
(1 row)
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C

**Giải thích:**

- approved_amount 50.000.000: hồ sơ đã được duyệt đủ số tiền xin vay.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng của hồ sơ B</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = 'ab0c2a67-08d4-4936-b67f-80a8baff6f0e'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 ab0c2a67-08d4-4936-b67f-80a8baff6f0e | t               | 1.0
(1 row)
```

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng của hồ sơ C</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = 'd2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2 | t               | 1.0
(1 row)
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>


### Thời điểm 1 · Xác nhận giải ngân khi chưa ký hợp đồng


Script gửi yêu cầu giải ngân hồ sơ A, đúng số tiền được duyệt.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/596f3a03-89c3-4019-9571-2651e7c48214/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: ac4f3472-bfca-4c75-9cfb-01759210321a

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
    "correlationId": "f69c7ffc-881a-4483-af91-f70d8d357fa7",
    "timestamp": "2026-12-08T07:45:54.278402Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hồ sơ sau request giải ngân khi chưa ký</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.action, e.reason_code, COALESCE(a.contract_signed_at <= '2026-12-08T07:45:54.278402Z', false) AS signed_by_then, (SELECT count(*) FROM disbursement_transaction d WHERE d.loan_application_id = a.id AND d.created_at <= '2026-12-08T07:45:54.278402Z') AS tickets_by_then FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = 'f69c7ffc-881a-4483-af91-f70d8d357fa7'"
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
scripts/demo/sql.sh saga "SELECT id, contract_signed, contract_version FROM loan_application WHERE id = '596f3a03-89c3-4019-9571-2651e7c48214'"
```

**Kỳ vọng:**

```text
                  id                  | contract_signed | contract_version 
--------------------------------------+-----------------+------------------
 596f3a03-89c3-4019-9571-2651e7c48214 | t               | 1.0
(1 row)
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A

**Giải thích:**

- contract_signed t (true): hợp đồng đã ký.

</details>

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/596f3a03-89c3-4019-9571-2651e7c48214/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 1d6172d2-e11e-41f4-8342-c8f571e2c6f2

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
    "correlationId": "a5fff395-3da5-42cf-b78b-a1af426b14f0",
    "timestamp": "2026-12-08T07:45:55.715689Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hồ sơ sau request giải ngân sai số tiền</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.action, e.reason_code, COALESCE(a.contract_signed_at <= '2026-12-08T07:45:55.715689Z', false) AS signed_by_then, (SELECT count(*) FROM disbursement_transaction d WHERE d.loan_application_id = a.id AND d.created_at <= '2026-12-08T07:45:55.715689Z') AS tickets_by_then FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = 'a5fff395-3da5-42cf-b78b-a1af426b14f0'"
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
POST /api/v1/loan-applications/596f3a03-89c3-4019-9571-2651e7c48214/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 84ea617f-fe88-4769-a092-092ae2d54c39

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
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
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

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
    "disbursementTransactionId": "6892bd71-1244-43d8-a164-eb1b08eabd18",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:45:56.604444Z"
  },
  "meta": {
    "correlationId": "b0778d72-c779-4d78-aa10-a452bfbe8f2f",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '6892bd71-1244-43d8-a164-eb1b08eabd18'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 6892bd71-1244-43d8-a164-eb1b08eabd18 | 596f3a03-89c3-4019-9571-2651e7c48214 | b0778d72-c779-4d78-aa10-a452bfbe8f2f | <UUID mã thao tác thu phí>
(1 row)
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A
- 6892bd71-1244-43d8-a164-eb1b08eabd18: disbursementTransactionId trong response BFF trả về ở Thời điểm 3
- b0778d72-c779-4d78-aa10-a452bfbe8f2f: meta.correlationId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
- fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.

</details>


### Thời điểm 4 · Gửi lại đúng request giải ngân


Ứng dụng không nhận được response nên gửi lại, cùng X-Idempotency-Key và cùng nội dung.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/596f3a03-89c3-4019-9571-2651e7c48214/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 84ea617f-fe88-4769-a092-092ae2d54c39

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
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
    "disbursementTransactionId": "6892bd71-1244-43d8-a164-eb1b08eabd18",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:45:56.604444Z"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "idempotencyReplayed": true
  }
}
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A
- 6892bd71-1244-43d8-a164-eb1b08eabd18: disbursementTransactionId trong response BFF trả về ở Thời điểm 3
- 2026-12-08T07:45:56.604444Z: acceptedAt trong response ở Thời điểm 3

**Giải thích:**

- Cùng disbursementTransactionId và acceptedAt: Saga trả lại câu trả lời đã lưu.
- idempotencyReplayed true: đây là kết quả của lần gửi trước.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
    "disbursementTransactionId": "6892bd71-1244-43d8-a164-eb1b08eabd18",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:45:56.604444Z"
  },
  "meta": {
    "correlationId": "ef138fdd-e407-4094-b0c9-80e3f2f51bb7",
    "idempotencyReplayed": true
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: số giao dịch sau khi gửi lại request</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT (SELECT count(*) FROM disbursement_transaction WHERE loan_application_id = '596f3a03-89c3-4019-9571-2651e7c48214') AS tickets, (SELECT count(*) FROM idempotency_record WHERE operation_type = 'CONFIRM_DISBURSEMENT' AND idempotency_key = '84ea617f-fe88-4769-a092-092ae2d54c39') AS key_records"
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
GET /api/v1/loan-applications/596f3a03-89c3-4019-9571-2651e7c48214
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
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
    "disbursementTransactionId": "6892bd71-1244-43d8-a164-eb1b08eabd18"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A
- 6892bd71-1244-43d8-a164-eb1b08eabd18: disbursementTransactionId trong response BFF trả về ở Thời điểm 3

**Giải thích:**

- applicationStatus DISBURSED: tiền đã được chuyển.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "596f3a03-89c3-4019-9571-2651e7c48214",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:45:48.988430Z",
    "updatedAt": "2026-12-08T07:45:57.140105Z",
    "disbursementTransactionId": "6892bd71-1244-43d8-a164-eb1b08eabd18"
  },
  "meta": {
    "correlationId": "f8e0ff2d-0857-470f-8137-6985d415a353",
    "timestamp": "2026-12-08T07:45:58.657374Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = '596f3a03-89c3-4019-9571-2651e7c48214'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 596f3a03-89c3-4019-9571-2651e7c48214 | DISBURSED          | <thời điểm cập nhật hồ sơ>
(1 row)
```

- 596f3a03-89c3-4019-9571-2651e7c48214: loanApplicationId của hồ sơ A

**Giải thích:**

- application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'b0778d72-c779-4d78-aa10-a452bfbe8f2f' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id              | result_status |            recorded_at            
-------------+---------------------------------------+---------------+-----------------------------------
 FEE_COLLECT | 4947ba9a-009a-4f03-aeca-6d7ef5e76833  | SUCCESS       | <thời điểm thu phí>
 CORE_POST   | <UUID mã tham chiếu lệnh chuyển tiền> | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
(2 rows)
```

- 4947ba9a-009a-4f03-aeca-6d7ef5e76833: fee_operation_id của giao dịch trong Saga ở Thời điểm 3

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. Saga không ghi vào bảng này.
- Thu phí trước, chuyển tiền sau, mỗi việc một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = '596f3a03-89c3-4019-9571-2651e7c48214'"
```

**Kỳ vọng:**

```text
           fee_operation_id           |  outcome  |         transaction_reference         | fee_amount | currency 
--------------------------------------+-----------+---------------------------------------+------------+----------
 4947ba9a-009a-4f03-aeca-6d7ef5e76833 | COLLECTED | <mã giao dịch phí do dịch vụ phí cấp> |     100000 | VND
(1 row)
```

- 4947ba9a-009a-4f03-aeca-6d7ef5e76833: fee_operation_id của giao dịch trong Saga ở Thời điểm 3

**Giải thích:**

- Dịch vụ phí đã thu đúng 100.000 VND, một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân đã hoàn tất ở Thời điểm 5</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '6892bd71-1244-43d8-a164-eb1b08eabd18'"
```

**Kỳ vọng:**

```text
 execution_status | attempt_count |         fee_transaction_ref          |               core_trace_no                |        core_reference_no        | failure_reason 
------------------+---------------+--------------------------------------+--------------------------------------------+---------------------------------+----------------
 COMPLETED        |             2 | 2cd8e126-46f2-495c-b62d-ada5bb459bac | <UUID mã tham chiếu Saga gửi Core Banking> | <mã giao dịch Core Banking cấp> | 
(1 row)
```

- 2cd8e126-46f2-495c-b62d-ada5bb459bac: transaction_reference phía dịch vụ phí ở Thời điểm 5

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
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount FROM simulator_core_transaction WHERE client_transaction_ref = 'cd6544cb-6b3f-493e-b658-b71b047ecd81'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount 
--------------------------------------+-----------------------+--------------------+--------------------
 cd6544cb-6b3f-493e-b658-b71b047ecd81 | CORE-d01ac1c1d0b34393 | BOOKED             |           50000000
(1 row)
```

- cd6544cb-6b3f-493e-b658-b71b047ecd81: core_trace_no của giao dịch trong Saga ở Thời điểm 5
- CORE-d01ac1c1d0b34393: core_reference_no của giao dịch trong Saga ở Thời điểm 5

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
POST /api/v1/loan-applications/ab0c2a67-08d4-4936-b67f-80a8baff6f0e/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: c50af270-0216-4a12-bcae-91e23a2dbd5e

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
    "loanApplicationId": "ab0c2a67-08d4-4936-b67f-80a8baff6f0e",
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

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "ab0c2a67-08d4-4936-b67f-80a8baff6f0e",
    "disbursementTransactionId": "2dcca8a8-572d-4b02-9cad-bafb8215b529",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:46:03.608004Z"
  },
  "meta": {
    "correlationId": "1558edd9-39a7-49fc-8645-5bcd40b0997b",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '2dcca8a8-572d-4b02-9cad-bafb8215b529'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 2dcca8a8-572d-4b02-9cad-bafb8215b529 | ab0c2a67-08d4-4936-b67f-80a8baff6f0e | 1558edd9-39a7-49fc-8645-5bcd40b0997b | <UUID mã thao tác thu phí>
(1 row)
```

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B
- 2dcca8a8-572d-4b02-9cad-bafb8215b529: disbursementTransactionId trong response BFF trả về ở Thời điểm 6
- 1558edd9-39a7-49fc-8645-5bcd40b0997b: meta.correlationId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- Saga đã tạo một giao dịch giải ngân cho hồ sơ này.
- correlation_id: mã của request. Saga gửi kèm mã này khi thu phí và chuyển tiền.
- fee_operation_id: mã thao tác thu phí, Saga tạo sẵn cùng giao dịch.

</details>


Script chờ worker xử lý rồi đọc hồ sơ qua BFF.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/ab0c2a67-08d4-4936-b67f-80a8baff6f0e
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ab0c2a67-08d4-4936-b67f-80a8baff6f0e",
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
    "disbursementTransactionId": "2dcca8a8-572d-4b02-9cad-bafb8215b529"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B
- 2dcca8a8-572d-4b02-9cad-bafb8215b529: disbursementTransactionId trong response BFF trả về ở Thời điểm 6

**Giải thích:**

- applicationStatus DISBURSEMENT_FAILED: kết quả thu phí là chắc chắn, nên Saga dừng giao dịch.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "ab0c2a67-08d4-4936-b67f-80a8baff6f0e",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSEMENT_FAILED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:45:50.375815Z",
    "updatedAt": "2026-12-08T07:46:03.796156Z",
    "disbursementTransactionId": "2dcca8a8-572d-4b02-9cad-bafb8215b529"
  },
  "meta": {
    "correlationId": "05e318e3-3825-44e9-96ff-4a7c4acbbf15",
    "timestamp": "2026-12-08T07:46:04.906254Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'ab0c2a67-08d4-4936-b67f-80a8baff6f0e'"
```

**Kỳ vọng:**

```text
                  id                  | application_status  |         updated_at         
--------------------------------------+---------------------+----------------------------
 ab0c2a67-08d4-4936-b67f-80a8baff6f0e | DISBURSEMENT_FAILED | <thời điểm cập nhật hồ sơ>
(1 row)
```

- ab0c2a67-08d4-4936-b67f-80a8baff6f0e: loanApplicationId của hồ sơ B

**Giải thích:**

- application_status DISBURSEMENT_FAILED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '1558edd9-39a7-49fc-8645-5bcd40b0997b' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id             |   result_status   |     recorded_at     
-------------+--------------------------------------+-------------------+---------------------
 FEE_COLLECT | 041d5a23-987d-4512-8314-a1e32b983b1a | BUSINESS_REJECTED | <thời điểm thu phí>
(1 row)
```

- 041d5a23-987d-4512-8314-a1e32b983b1a: fee_operation_id của giao dịch trong Saga ở Thời điểm 6

**Giải thích:**

- Chỉ có một dòng FEE_COLLECT và không có CORE_POST: phí chưa thu được thì Core Banking không bị gọi.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = 'ab0c2a67-08d4-4936-b67f-80a8baff6f0e'"
```

**Kỳ vọng:**

```text
           fee_operation_id           | outcome  | transaction_reference | fee_amount | currency 
--------------------------------------+----------+-----------------------+------------+----------
 041d5a23-987d-4512-8314-a1e32b983b1a | DECLINED |                       |     100000 | VND
(1 row)
```

- 041d5a23-987d-4512-8314-a1e32b983b1a: fee_operation_id của giao dịch trong Saga ở Thời điểm 6

**Giải thích:**

- outcome DECLINED, transaction_reference trống: không có tiền phí nào được thu.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân thất bại ở Thời điểm 6</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '2dcca8a8-572d-4b02-9cad-bafb8215b529'"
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
POST /api/v1/loan-applications/d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2/disbursements
Authorization: Bearer <token của khách hàng>
X-Idempotency-Key: 2e43ec2e-af12-4e7c-8c56-fa125c1804d8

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
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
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

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C

**Giải thích:**

- 202 Accepted: Saga đã nhận yêu cầu. Thu phí và chuyển tiền chạy ở nền, nên BFF trả lời ngay.
- applicationStatus DISBURSING: hồ sơ đang giải ngân.

**Thực tế:**

```http
HTTP 202 Accepted

{
  "data": {
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
    "disbursementTransactionId": "9b2f6733-a31b-453f-9082-ec49c29259c4",
    "applicationStatus": "DISBURSING",
    "acceptedAt": "2026-12-08T07:46:10.068057Z"
  },
  "meta": {
    "correlationId": "f4f71260-533e-4deb-a59f-04a5404fbf2c",
    "idempotencyReplayed": false
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân vừa tạo ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, loan_application_id, correlation_id, fee_operation_id FROM disbursement_transaction WHERE id = '9b2f6733-a31b-453f-9082-ec49c29259c4'"
```

**Kỳ vọng:**

```text
                  id                  |         loan_application_id          |            correlation_id            |      fee_operation_id      
--------------------------------------+--------------------------------------+--------------------------------------+----------------------------
 9b2f6733-a31b-453f-9082-ec49c29259c4 | d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2 | f4f71260-533e-4deb-a59f-04a5404fbf2c | <UUID mã thao tác thu phí>
(1 row)
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C
- 9b2f6733-a31b-453f-9082-ec49c29259c4: disbursementTransactionId trong response BFF trả về ở Thời điểm 7
- f4f71260-533e-4deb-a59f-04a5404fbf2c: meta.correlationId trong response BFF trả về ở Thời điểm 7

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
scripts/demo/sql.sh saga "SELECT execution_status, fee_transaction_ref, core_trace_no, failure_reason FROM disbursement_transaction WHERE id = '9b2f6733-a31b-453f-9082-ec49c29259c4'"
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
GET /api/v1/loan-applications/d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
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
    "disbursementTransactionId": "9b2f6733-a31b-453f-9082-ec49c29259c4"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C
- 9b2f6733-a31b-453f-9082-ec49c29259c4: disbursementTransactionId trong response BFF trả về ở Thời điểm 7

**Giải thích:**

- applicationStatus DISBURSING: khách hàng thấy hồ sơ vẫn đang giải ngân.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSING",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:45:51.601855Z",
    "updatedAt": "2026-12-08T07:46:10.068057Z",
    "disbursementTransactionId": "9b2f6733-a31b-453f-9082-ec49c29259c4"
  },
  "meta": {
    "correlationId": "b73c6a2f-daab-401f-8cb6-88d1a1bc2536",
    "timestamp": "2026-12-08T07:46:12.124097Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'd2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2 | DISBURSING         | <thời điểm cập nhật hồ sơ>
(1 row)
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C

**Giải thích:**

- application_status DISBURSING: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 7</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'f4f71260-533e-4deb-a59f-04a5404fbf2c' ORDER BY recorded_at LIMIT 1"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id             | result_status |         recorded_at         
-------------+--------------------------------------+---------------+-----------------------------
 FEE_COLLECT | 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91 | UNAVAILABLE   | <thời điểm thu phí lần đầu>
(1 row)
```

- 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Câu truy vấn chỉ lấy lệnh đầu tiên: dịch vụ phí nhận lệnh nhưng báo UNAVAILABLE.

</details>


### Thời điểm 8 · Dịch vụ phí hoạt động lại: worker tự thử lại


Dịch vụ phí hoạt động bình thường. Script không gửi thêm request nào, chỉ chờ worker thử lại.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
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
    "disbursementTransactionId": "9b2f6733-a31b-453f-9082-ec49c29259c4"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C
- 9b2f6733-a31b-453f-9082-ec49c29259c4: disbursementTransactionId trong response BFF trả về ở Thời điểm 7

**Giải thích:**

- applicationStatus DISBURSED: giải ngân hoàn tất mà khách hàng không phải làm lại.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2",
    "productCode": "CONSUMER_CASH_LOAN_V1",
    "requestedAmount": 50000000,
    "approvedAmount": 50000000,
    "currency": "VND",
    "termMonths": 24,
    "loanPurpose": "Sửa nhà",
    "applicationStatus": "DISBURSED",
    "contractSigned": true,
    "submittedAt": "2026-12-08T07:45:51.601855Z",
    "updatedAt": "2026-12-08T07:46:25.798097Z",
    "disbursementTransactionId": "9b2f6733-a31b-453f-9082-ec49c29259c4"
  },
  "meta": {
    "correlationId": "3b7d39d6-27b2-451b-ae40-8e78cbc8f2ab",
    "timestamp": "2026-12-08T07:46:26.447408Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: trạng thái hồ sơ trong Saga ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, updated_at FROM loan_application WHERE id = 'd2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2'"
```

**Kỳ vọng:**

```text
                  id                  | application_status |         updated_at         
--------------------------------------+--------------------+----------------------------
 d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2 | DISBURSED          | <thời điểm cập nhật hồ sơ>
(1 row)
```

- d2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2: loanApplicationId của hồ sơ C

**Giải thích:**

- application_status DISBURSED: Saga lưu đúng trạng thái mà BFF vừa trả về.

</details>


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được khi giải ngân ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, operation_id, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'f4f71260-533e-4deb-a59f-04a5404fbf2c' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
  call_name  |             operation_id              | result_status |            recorded_at            
-------------+---------------------------------------+---------------+-----------------------------------
 FEE_COLLECT | 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91  | UNAVAILABLE   | <thời điểm thu phí lần đầu>
 FEE_COLLECT | 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91  | SUCCESS       | <thời điểm thu phí lần hai>
 CORE_POST   | <UUID mã tham chiếu lệnh chuyển tiền> | SUCCESS       | <thời điểm nhận lệnh chuyển tiền>
(3 rows)
```

- 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Hai lệnh FEE_COLLECT cùng operation_id: lần thử lại dùng đúng mã thao tác phí cũ, nên dịch vụ phí nhận ra đây là cùng một lần thu.
- recorded_at của hai lệnh cách nhau khoảng 15 giây, bằng thời gian lease.
- CORE_POST chỉ xuất hiện sau khi thu phí thành công.

</details>


<details>
<summary><b>Hướng dẫn xác minh: kết quả thu phí phía dịch vụ phí ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT fee_operation_id, outcome, transaction_reference, fee_amount, currency FROM simulator_fee_operation WHERE application_reference = 'd2cce2c4-b9f4-445f-a6ad-f1bc18fde4e2'"
```

**Kỳ vọng:**

```text
           fee_operation_id           |  outcome  |         transaction_reference         | fee_amount | currency 
--------------------------------------+-----------+---------------------------------------+------------+----------
 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91 | COLLECTED | <mã giao dịch phí do dịch vụ phí cấp> |     100000 | VND
(1 row)
```

- 52fa4fa4-4396-4dc6-b1ee-f2d5affa2b91: fee_operation_id của giao dịch trong Saga ở Thời điểm 7

**Giải thích:**

- Chỉ có một kết quả thu phí cho hồ sơ C: phí được thu một lần.

</details>


<details>
<summary><b>Hướng dẫn xác minh: giao dịch giải ngân đã hoàn tất ở Thời điểm 8</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT execution_status, attempt_count, fee_transaction_ref, core_trace_no, core_reference_no, failure_reason FROM disbursement_transaction WHERE id = '9b2f6733-a31b-453f-9082-ec49c29259c4'"
```

**Kỳ vọng:**

```text
 execution_status | attempt_count |         fee_transaction_ref          |               core_trace_no                |        core_reference_no        | failure_reason 
------------------+---------------+--------------------------------------+--------------------------------------------+---------------------------------+----------------
 COMPLETED        |             3 | 67bb66b0-70db-4584-bc6c-c02c4087219a | <UUID mã tham chiếu Saga gửi Core Banking> | <mã giao dịch Core Banking cấp> | 
(1 row)
```

- 67bb66b0-70db-4584-bc6c-c02c4087219a: transaction_reference phía dịch vụ phí ở Thời điểm 8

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
scripts/demo/sql.sh simulator "SELECT client_transaction_ref, host_transaction_id, transaction_status, transaction_amount FROM simulator_core_transaction WHERE client_transaction_ref = '68478587-12c1-4bd0-aac9-0e962565a97f'"
```

**Kỳ vọng:**

```text
        client_transaction_ref        |  host_transaction_id  | transaction_status | transaction_amount 
--------------------------------------+-----------------------+--------------------+--------------------
 68478587-12c1-4bd0-aac9-0e962565a97f | CORE-352ffec16eeb4750 | BOOKED             |           50000000
(1 row)
```

- 68478587-12c1-4bd0-aac9-0e962565a97f: core_trace_no của giao dịch trong Saga ở Thời điểm 8
- CORE-352ffec16eeb4750: core_reference_no của giao dịch trong Saga ở Thời điểm 8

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

