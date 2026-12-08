# Demo ký hợp đồng an toàn: đúng chủ hồ sơ, đúng trạng thái, đúng OTP

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng có một hồ sơ vay đã được duyệt và ký hợp đồng bằng mã OTP.
- Khách hàng này còn có một hồ sơ bị từ chối.
- Một khách hàng khác biết ID của hồ sơ được duyệt và thử đọc, thử ký.
- Ứng dụng di động có thể gửi lại request ký khi không nhận được response.


**Xử lý sai thường gặp**

- Chỉ kiểm tra đăng nhập, không kiểm tra hồ sơ thuộc về ai.
  - Khách hàng khác đọc hoặc ký được hồ sơ chỉ nhờ biết ID.
- Trả lỗi "không có quyền" cho hồ sơ của người khác.
  - Người ngoài biết được ID nào là thật.
- Ký lại làm đổi thời điểm ký hoặc phiên bản hợp đồng.
  - Mất bằng chứng về lần ký đầu tiên.
- Không ghi lại các lần truy cập trái phép.
  - Đội vận hành không có dữ liệu để điều tra.


**Xử lý đúng (kỳ vọng)**

- Khách hàng khác nhận 404 giống hệt như với ID không tồn tại, khi đọc và khi ký.
- OTP sai: 422, hợp đồng không được ký.
- OTP đúng: hợp đồng được ký.
- Gửi lại đúng request ký: trả kết quả của lần ký đầu, không ghi gì thêm.
- Ký phiên bản khác hoặc ký hồ sơ không ở trạng thái APPROVED: 409, dữ liệu không đổi.
- Truy cập hồ sơ của người khác và vi phạm trạng thái được ghi vào bảng audit bảo mật.

**Tài liệu highlight Bảo mật và audit:** [docs/highlights/security-audit.md](../../docs/highlights/security-audit.md)


**Tổng quan cách làm của script**

1. Chuẩn bị một hồ sơ được duyệt và một hồ sơ bị từ chối của khách hàng chính.
2. Thời điểm 1: khách hàng khác đọc và ký hồ sơ được duyệt, so với một ID không tồn tại.
3. Thời điểm 2: chủ hồ sơ gửi OTP sai.
4. Thời điểm 3: chủ hồ sơ gửi OTP đúng.
5. Thời điểm 4: gửi lại đúng request ký.
6. Thời điểm 5: ký lại với phiên bản hợp đồng khác.
7. Thời điểm 6: ký hồ sơ đã bị từ chối.
8. Sau mỗi thao tác, đọc database của Saga hoặc của Simulator.


## Báo cáo kết quả và tiến trình demo


### Chuẩn bị


Script đăng nhập khách hàng chính customer-user-001, đọc tài khoản nhận tiền từ dashboard, upload một chứng từ thu nhập rồi nộp hai hồ sơ (không in request).


<details>
<summary><b>Hướng dẫn xác minh: chứng từ đã upload ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT document_reference, document_type, original_file_name, size_bytes, stored_at FROM simulator_dms_object WHERE document_reference = 'DMS-OBJ-cdbb9f7ace0042b58638d272caa8ef0e'"
```

**Kỳ vọng:**

```text
            document_reference            | document_type | original_file_name | size_bytes |        stored_at         
------------------------------------------+---------------+--------------------+------------+--------------------------
 DMS-OBJ-cdbb9f7ace0042b58638d272caa8ef0e | INCOME_PROOF  | income-proof.pdf   |      13062 | <thời điểm lưu chứng từ>
(1 row)
```

- DMS-OBJ-cdbb9f7ace0042b58638d272caa8ef0e: documentId trong response upload chứng từ ở phần Chuẩn bị

**Giải thích:**

- Simulator đóng vai hệ thống lưu tài liệu (DMS) và đã nhận đúng file script upload.

</details>


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ được duyệt ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, customer_subject, requested_amount, application_status FROM loan_application WHERE id = '6f418994-26c8-4ec9-b628-656895f3abe1'"
```

**Kỳ vọng:**

```text
                  id                  | customer_subject  | requested_amount | application_status 
--------------------------------------+-------------------+------------------+--------------------
 6f418994-26c8-4ec9-b628-656895f3abe1 | customer-user-001 |         50000000 | APPROVED
(1 row)
```

- customer-user-001: claim sub trong token của khách hàng chính customer-user-001
- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt

**Giải thích:**

- customer_subject: hồ sơ thuộc về khách hàng chính customer-user-001.
- application_status APPROVED: đúng trạng thái demo cần.

</details>


Script bật lỗi giả lập AML_HARD_HIT trên Simulator, để hồ sơ thứ hai bị từ chối.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở phần Chuẩn bị</b></summary>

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


<details>
<summary><b>Hướng dẫn xác minh: hồ sơ bị từ chối ở phần Chuẩn bị</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, customer_subject, requested_amount, application_status FROM loan_application WHERE id = '69c4b810-4d1d-411b-a826-e7269586cca7'"
```

**Kỳ vọng:**

```text
                  id                  | customer_subject  | requested_amount | application_status 
--------------------------------------+-------------------+------------------+--------------------
 69c4b810-4d1d-411b-a826-e7269586cca7 | customer-user-001 |         50000000 | REJECTED
(1 row)
```

- customer-user-001: claim sub trong token của khách hàng chính customer-user-001
- 69c4b810-4d1d-411b-a826-e7269586cca7: loanApplicationId của hồ sơ bị từ chối

**Giải thích:**

- customer_subject: hồ sơ thuộc về khách hàng chính customer-user-001.
- application_status REJECTED: đúng trạng thái demo cần.

</details>


### Thời điểm 1 · Khách hàng khác đọc và ký hồ sơ không phải của mình


Script đăng nhập khách hàng thứ hai customer-user-002. Người này biết loanApplicationId của hồ sơ được duyệt.


**1. Đọc hồ sơ của người khác**

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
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

- 404 chứ không phải 403: response không xác nhận hồ sơ này có tồn tại.

**Thực tế:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "de5d4373-22dd-4123-84bd-72f8a958aa69",
    "timestamp": "2026-12-08T07:45:38.806891Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit của request đọc hồ sơ của người khác</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT event_type, action, reason_code, principal_id, resource_id FROM security_audit_event WHERE correlation_id = 'de5d4373-22dd-4123-84bd-72f8a958aa69'"
```

**Kỳ vọng:**

```text
          event_type          |      action      |    reason_code     |   principal_id    |             resource_id              
------------------------------+------------------+--------------------+-------------------+--------------------------------------
 RESOURCE_OWNERSHIP_VIOLATION | READ_APPLICATION | OWNERSHIP_MISMATCH | customer-user-002 | 6f418994-26c8-4ec9-b628-656895f3abe1
(1 row)
```

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt
- customer-user-002: claim sub trong token của khách hàng thứ hai customer-user-002

**Giải thích:**

- Bên ngoài chỉ thấy 404, nhưng Saga ghi rõ: ai (principal_id) đã thử đọc hồ sơ nào (resource_id).

</details>


**2. Đọc một ID không tồn tại**


Script tạo ngẫu nhiên một ID không thuộc hồ sơ nào.

**→ Script gửi tới BFF**

```http
GET /api/v1/loan-applications/86ded6fb-c0f1-4d27-b892-43580fef5fd2
Authorization: Bearer <token của khách hàng>
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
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

- Giống hệt lỗi ở request 1, chỉ khác correlationId và timestamp.

**Thực tế:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "5a201a5e-f23a-4aa2-ae99-6aac49557404",
    "timestamp": "2026-12-08T07:45:39.587334Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit của request đọc ID không tồn tại</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT count(*) AS audit_events FROM security_audit_event WHERE correlation_id = '5a201a5e-f23a-4aa2-ae99-6aac49557404'"
```

**Kỳ vọng:**

```text
 audit_events 
--------------
            0
(1 row)
```

**Giải thích:**

- Không có hồ sơ nào mang ID này, nên không có dữ liệu của ai bị truy cập và Saga không ghi audit.

</details>


**3. Ký hồ sơ của người khác bằng đúng OTP**


Báo cáo luôn che mã OTP thành ******.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "1.0",
  "otpCode": "******"
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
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

- Kiểm tra quyền sở hữu chạy trước, nên OTP đúng cũng không giúp được.

**Thực tế:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "7dbcabec-62e0-43af-adfb-4b8e4f09ed1f",
    "timestamp": "2026-12-08T07:45:40.379218Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hợp đồng sau request ký hồ sơ của người khác</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.action, e.reason_code, e.principal_id, COALESCE(a.contract_signed_at <= '2026-12-08T07:45:40.379218Z', false) AS signed_by_then FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = '7dbcabec-62e0-43af-adfb-4b8e4f09ed1f'"
```

**Kỳ vọng:**

```text
          event_type          |    action     |    reason_code     |   principal_id    | signed_by_then 
------------------------------+---------------+--------------------+-------------------+----------------
 RESOURCE_OWNERSHIP_VIOLATION | SIGN_CONTRACT | OWNERSHIP_MISMATCH | customer-user-002 | f
(1 row)
```

- customer-user-002: claim sub trong token của khách hàng thứ hai customer-user-002

**Giải thích:**

- Saga ghi lại lần thử ký.
- signed_by_then f: tính đến lúc BFF trả lời, hợp đồng chưa được ký.

</details>


**4. Ký một ID không tồn tại**

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/86ded6fb-c0f1-4d27-b892-43580fef5fd2/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "1.0",
  "otpCode": "******"
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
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

- Giống hệt lỗi ở request 3, chỉ khác correlationId và timestamp.

**Thực tế:**

```http
HTTP 404 Not Found

{
  "error": {
    "code": "RESOURCE_NOT_FOUND",
    "message": "The requested resource was not found.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "764d1c14-763d-45f2-8f0c-62795c8fa07f",
    "timestamp": "2026-12-08T07:45:41.226952Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit của request ký ID không tồn tại</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT count(*) AS audit_events FROM security_audit_event WHERE correlation_id = '764d1c14-763d-45f2-8f0c-62795c8fa07f'"
```

**Kỳ vọng:**

```text
 audit_events 
--------------
            0
(1 row)
```

**Giải thích:**

- Không có hồ sơ nào mang ID này, nên không có dữ liệu của ai bị truy cập và Saga không ghi audit.

</details>


### Thời điểm 2 · Chủ hồ sơ gửi OTP sai


Script đăng nhập lại khách hàng chính customer-user-001 và gửi một mã OTP sai.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "1.0",
  "otpCode": "******"
}
```

**← BFF trả về**

**Kỳ vọng:**

```http
HTTP 422 Unprocessable Entity

{
  "error": {
    "code": "OTP_VERIFICATION_FAILED",
    "message": "The OTP could not be verified.",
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

- 422 OTP_VERIFICATION_FAILED: hồ sơ và trạng thái hợp lệ, chỉ mã OTP không đúng.

**Thực tế:**

```http
HTTP 422 Unprocessable Entity

{
  "error": {
    "code": "OTP_VERIFICATION_FAILED",
    "message": "The OTP could not be verified.",
    "retryable": false,
    "details": []
  },
  "meta": {
    "correlationId": "e41fcfbe-ded0-46e6-bcde-04315562df4c",
    "timestamp": "2026-12-08T07:45:42.148965Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng và audit sau request OTP sai</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, COALESCE(contract_signed_at <= '2026-12-08T07:45:42.148965Z', false) AS signed_by_then, (SELECT count(*) FROM security_audit_event WHERE correlation_id = 'e41fcfbe-ded0-46e6-bcde-04315562df4c') AS audit_events FROM loan_application WHERE id = '6f418994-26c8-4ec9-b628-656895f3abe1'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | signed_by_then | audit_events 
--------------------------------------+--------------------+----------------+--------------
 6f418994-26c8-4ec9-b628-656895f3abe1 | APPROVED           | f              |            0
(1 row)
```

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt

**Giải thích:**

- signed_by_then f: tính đến lúc BFF trả lời, hợp đồng chưa được ký.
- audit_events 0: nhập sai OTP không được ghi vào bảng audit bảo mật.

</details>


### Thời điểm 3 · Chủ hồ sơ gửi OTP đúng

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1/contract-signatures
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
    "loanApplicationId": "6f418994-26c8-4ec9-b628-656895f3abe1",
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

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt

**Giải thích:**

- Hợp đồng phiên bản 1.0 được ký.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6f418994-26c8-4ec9-b628-656895f3abe1",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "2026-12-08T07:45:43.053874Z"
  },
  "meta": {
    "correlationId": "b6aec95d-a21e-45fb-bdb6-474cade1b7ca",
    "timestamp": "2026-12-08T07:45:43.065849Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng vừa ký</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, application_status, contract_signed, contract_version, contract_signed_at, version FROM loan_application WHERE id = '6f418994-26c8-4ec9-b628-656895f3abe1'"
```

**Kỳ vọng:**

```text
                  id                  | application_status | contract_signed | contract_version |   contract_signed_at    |             version             
--------------------------------------+--------------------+-----------------+------------------+-------------------------+---------------------------------
 6f418994-26c8-4ec9-b628-656895f3abe1 | APPROVED           | t               | 1.0              | <thời điểm ký hợp đồng> | <số phiên bản của dòng dữ liệu>
(1 row)
```

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt

**Giải thích:**

- Saga lưu chữ ký. Hồ sơ vẫn ở APPROVED.
- version: số tăng mỗi lần dòng dữ liệu của hồ sơ bị ghi. Thời điểm 4 và 5 đối chiếu lại số này.

</details>


### Thời điểm 4 · Gửi lại đúng request ký


Ứng dụng không nhận được response nên gửi lại cùng nội dung.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1/contract-signatures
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
    "loanApplicationId": "6f418994-26c8-4ec9-b628-656895f3abe1",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "2026-12-08T07:45:43.053874Z"
  },
  "meta": {
    "correlationId": "<UUID của request này>",
    "timestamp": "<thời điểm BFF trả lời>"
  }
}
```

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt
- 2026-12-08T07:45:43.053874Z: contractSignedAt trong response ở Thời điểm 3

**Giải thích:**

- 200 và contractSignedAt không đổi: Saga trả lại kết quả của lần ký đầu.
- Với hợp đồng đã ký cùng phiên bản, Saga trả kết quả mà không kiểm tra lại OTP. Chỉ chủ hồ sơ nhận được, và không có gì được ghi.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "loanApplicationId": "6f418994-26c8-4ec9-b628-656895f3abe1",
    "contractVersion": "1.0",
    "contractSigned": true,
    "contractSignedAt": "2026-12-08T07:45:43.053874Z"
  },
  "meta": {
    "correlationId": "856f29c0-dd49-4a96-a575-aabc0e95df5b",
    "timestamp": "2026-12-08T07:45:44.003317Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: hợp đồng sau khi gửi lại request ký</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT id, contract_version, contract_signed_at, version FROM loan_application WHERE id = '6f418994-26c8-4ec9-b628-656895f3abe1'"
```

**Kỳ vọng:**

```text
                  id                  | contract_version |      contract_signed_at       | version 
--------------------------------------+------------------+-------------------------------+---------
 6f418994-26c8-4ec9-b628-656895f3abe1 | 1.0              | 2026-12-08 07:45:43.053874+00 |       2
(1 row)
```

- 6f418994-26c8-4ec9-b628-656895f3abe1: loanApplicationId của hồ sơ được duyệt
- 2026-12-08 07:45:43.053874+00: contract_signed_at trong Saga ở Thời điểm 3

**Giải thích:**

- contract_signed_at và version giống Thời điểm 3: request gửi lại không ghi gì vào hồ sơ.

</details>


### Thời điểm 5 · Ký lại với một phiên bản hợp đồng khác


Script gửi phiên bản 2.0 sau khi hợp đồng 1.0 đã được ký.

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/6f418994-26c8-4ec9-b628-656895f3abe1/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "2.0",
  "otpCode": "******"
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

- 409: mỗi hồ sơ chỉ ký một lần.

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
    "correlationId": "0aaabdb4-d51b-4014-9506-43570e822c04",
    "timestamp": "2026-12-08T07:45:44.970230Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hợp đồng sau request ký phiên bản 2.0</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.reason_code, a.contract_version, a.contract_signed_at, a.version FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = '0aaabdb4-d51b-4014-9506-43570e822c04'"
```

**Kỳ vọng:**

```text
            event_type            |        reason_code        | contract_version |      contract_signed_at       | version 
----------------------------------+---------------------------+------------------+-------------------------------+---------
 APPLICATION_STATE_GUARD_REJECTED | CONTRACT_VERSION_CONFLICT | 1.0              | 2026-12-08 07:45:43.053874+00 |       2
(1 row)
```

- 2026-12-08 07:45:43.053874+00: contract_signed_at trong Saga ở Thời điểm 3

**Giải thích:**

- Saga ghi audit với lý do CONTRACT_VERSION_CONFLICT.
- Chữ ký phiên bản 1.0 và version của dòng dữ liệu không đổi.

</details>


### Thời điểm 6 · Ký hợp đồng cho hồ sơ đã bị từ chối

**→ Script gửi tới BFF**

```http
POST /api/v1/loan-applications/69c4b810-4d1d-411b-a826-e7269586cca7/contract-signatures
Authorization: Bearer <token của khách hàng>

{
  "contractVersion": "1.0",
  "otpCode": "******"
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

- 409: chỉ hồ sơ APPROVED mới được ký. Saga kiểm tra trạng thái trước OTP, nên OTP đúng cũng không giúp được.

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
    "correlationId": "a852663e-41d1-44f6-ae08-302cd7dd7dd6",
    "timestamp": "2026-12-08T07:45:45.935124Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: audit và hợp đồng sau request ký hồ sơ bị từ chối</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh saga "SELECT e.event_type, e.reason_code, a.application_status, a.contract_signed FROM security_audit_event e JOIN loan_application a ON a.id = e.resource_id WHERE e.correlation_id = 'a852663e-41d1-44f6-ae08-302cd7dd7dd6'"
```

**Kỳ vọng:**

```text
            event_type            |       reason_code        | application_status | contract_signed 
----------------------------------+--------------------------+--------------------+-----------------
 APPLICATION_STATE_GUARD_REJECTED | APPLICATION_NOT_APPROVED | REJECTED           | f
(1 row)
```

**Giải thích:**

- Saga ghi audit với lý do APPLICATION_NOT_APPROVED. Hồ sơ bị từ chối vẫn chưa ký.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Saga
    participant Simulator as Simulator<br/>(AML, DMS)
    Note over Script,Simulator: Chuẩn bị
    Note over Script,BFF: Khách hàng chính đọc tài khoản nhận tiền, upload chứng từ thu nhập
    Script ->> BFF: Nộp hồ sơ thứ nhất
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Note over Saga: Hồ sơ APPROVED
    Script ->> Simulator: Bật lỗi giả lập AML_HARD_HIT
    Script ->> BFF: Nộp hồ sơ thứ hai
    BFF ->> Saga: Chuyển yêu cầu nộp hồ sơ
    Saga ->> Simulator: AML_SCREEN
    Simulator -->> Saga: HARD_HIT
    Note over Saga: Hồ sơ REJECTED
    Note over Script,Simulator: Thời điểm 1 · Khách hàng khác đọc và ký hồ sơ không phải của mình
    Note over Script: Đăng nhập khách hàng thứ hai
    Script ->> BFF: Đọc hồ sơ được duyệt
    BFF ->> Saga: Đọc hồ sơ
    Note over Saga: Ghi audit OWNERSHIP_MISMATCH
    Saga -->> BFF: Không tìm thấy
    BFF -->> Script: 404
    Script ->> BFF: Đọc ID không tồn tại
    BFF ->> Saga: Đọc hồ sơ
    Saga -->> BFF: Không tìm thấy
    BFF -->> Script: 404
    Script ->> BFF: Ký hồ sơ được duyệt
    BFF ->> Saga: Ký hợp đồng
    Note over Saga: Ghi audit OWNERSHIP_MISMATCH
    Saga -->> BFF: Không tìm thấy
    BFF -->> Script: 404
    Script ->> BFF: Ký ID không tồn tại
    BFF ->> Saga: Ký hợp đồng
    Saga -->> BFF: Không tìm thấy
    BFF -->> Script: 404
    Note over Script,Simulator: Thời điểm 2 · Chủ hồ sơ gửi OTP sai
    Note over Script: Đăng nhập lại khách hàng chính
    Script ->> BFF: Ký 1.0, OTP sai
    BFF ->> Saga: Ký hợp đồng
    Saga -->> BFF: OTP không đúng
    BFF -->> Script: 422
    Note over Script,Simulator: Thời điểm 3 · Chủ hồ sơ gửi OTP đúng
    Script ->> BFF: Ký 1.0, OTP đúng
    BFF ->> Saga: Ký hợp đồng
    Note over Saga: Lưu chữ ký
    Saga -->> BFF: Đã ký
    BFF -->> Script: 200
    Note over Script,Simulator: Thời điểm 4 · Gửi lại đúng request ký
    Script ->> BFF: Ký 1.0, gửi lại
    BFF ->> Saga: Ký hợp đồng
    Saga -->> BFF: Kết quả của lần ký đầu
    BFF -->> Script: 200
    Note over Script,Simulator: Thời điểm 5 · Ký lại với một phiên bản hợp đồng khác
    Script ->> BFF: Ký 2.0
    BFF ->> Saga: Ký hợp đồng
    Note over Saga: Ghi audit CONTRACT_VERSION_CONFLICT
    Saga -->> BFF: Sai trạng thái
    BFF -->> Script: 409
    Note over Script,Simulator: Thời điểm 6 · Ký hợp đồng cho hồ sơ đã bị từ chối
    Script ->> BFF: Ký hồ sơ bị từ chối
    BFF ->> Saga: Ký hợp đồng
    Note over Saga: Ghi audit APPLICATION_NOT_APPROVED
    Saga -->> BFF: Sai trạng thái
    BFF -->> Script: 409
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Khách hàng khác nhận 404 giống hệt như với ID không tồn tại, khi đọc và khi ký.
  - Bằng chứng: bốn response ở Thời điểm 1.
- OTP sai: 422, hợp đồng không được ký.
  - Bằng chứng: response và xác minh hợp đồng ở Thời điểm 2.
- OTP đúng: hợp đồng được ký.
  - Bằng chứng: response và xác minh hợp đồng ở Thời điểm 3.
- Gửi lại đúng request ký: trả kết quả của lần ký đầu, không ghi gì thêm.
  - Bằng chứng: response và xác minh hợp đồng ở Thời điểm 4.
- Ký phiên bản khác hoặc ký hồ sơ không ở trạng thái APPROVED: 409, dữ liệu không đổi.
  - Bằng chứng: response và xác minh ở Thời điểm 5 và 6.
- Truy cập hồ sơ của người khác và vi phạm trạng thái được ghi vào bảng audit bảo mật.
  - Bằng chứng: xác minh audit ở Thời điểm 1, 5 và 6.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

