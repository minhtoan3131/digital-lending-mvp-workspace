# Demo hệ thống xử lý khi CRM hoặc Core Banking gặp lỗi

> **Cách đọc output**
>
> - Kỳ vọng: là output đúng theo nghiệp vụ, cần đạt được.
> - Trong Kỳ vọng, giá trị sinh mới ở mỗi lần chạy được viết dạng <...>.
> - Thực tế: output sinh ra bởi demo.
> - Giá trị tự điền: lấy từ kết quả thực tế của demo.
> - Kết luận Đạt khi Thực tế khớp Kỳ vọng. Không đạt kèm từng chỗ lệch, và script dừng ngay ở đó.
> - Hướng dẫn xác minh: lệnh để xác minh trực tiếp khi nghi ngờ hoặc cần kiểm chứng kết quả demo.


**Kịch bản tình huống**

- Khách hàng mở màn hình chính (dashboard) của ứng dụng.
- BFF lấy tên khách hàng từ CRM và số dư tài khoản từ Core Banking để trả về dashboard.
- Một trong hai hệ thống gặp lỗi và không trả được dữ liệu.


**Xử lý sai thường gặp**

- Một hệ thống lỗi thì trả lỗi cho cả dashboard.
  - Khách hàng không xem được gì, dù hệ thống còn lại vẫn trả được dữ liệu.
- Không lấy được số dư thì trả về 0.
  - Khách hàng hiểu là tài khoản đã hết tiền.
- Gọi lại liên tục hệ thống đang lỗi.
  - Khách hàng phải chờ lâu hơn, còn hệ thống đang lỗi nhận thêm request.


**Xử lý đúng (kỳ vọng)**

- Dashboard vẫn trả về HTTP 200, phần dữ liệu lấy được vẫn hiển thị.
- CRM lỗi: BFF trả lời chào chung "Dear customer" và đánh dấu sourceStatus FALLBACK.
- Core Banking không trả được số dư: availableBalance là null với balanceStatus UNAVAILABLE, không phải 0.
- Trong một lần mở dashboard, BFF chỉ gọi hệ thống đang lỗi đúng một lần.

**Tài liệu highlight Kiểm thử bằng lỗi có chủ đích:** [docs/highlights/fault-injection.md](../../docs/highlights/fault-injection.md)


**Tổng quan cách làm của script**

1. Thời điểm 1: mở dashboard khi cả hai hệ thống bình thường, để có kết quả đối chiếu.
2. Thời điểm 2: bật lỗi giả lập CRM_UNAVAILABLE trên Simulator, rồi mở dashboard.
3. Thời điểm 3: bật lỗi giả lập CORE_BALANCE_UNAVAILABLE trên Simulator, rồi mở dashboard.
4. Ở mỗi thời điểm, đối chiếu response của BFF và nhật ký các lệnh mà Simulator nhận được.


## Báo cáo kết quả và tiến trình demo


### Thời điểm 1 · Cả hai hệ thống hoạt động bình thường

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

- greeting.text có tên khách hàng lấy từ CRM, sourceStatus AVAILABLE.
- account.availableBalance là số dư lấy từ Core Banking, balanceStatus AVAILABLE.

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
    "correlationId": "aa1292a4-4680-47a2-bebc-0d9aad113213",
    "timestamp": "2026-12-08T07:44:56.438315Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được ở Thời điểm 1</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = 'aa1292a4-4680-47a2-bebc-0d9aad113213' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
    call_name     | result_status |            recorded_at             
------------------+---------------+------------------------------------
 CRM_GET          | SUCCESS       | <thời điểm CRM nhận lệnh>
 CORE_BALANCE_GET | SUCCESS       | <thời điểm Core Banking nhận lệnh>
(2 rows)
```

**Giải thích:**

- Bảng nhật ký này do Simulator tự ghi khi nhận lệnh. BFF không ghi vào bảng này.
- CRM_GET: lệnh lấy thông tin khách hàng từ CRM.
- CORE_BALANCE_GET: lệnh lấy số dư từ Core Banking.

</details>


### Thời điểm 2 · CRM gặp lỗi


Script bật lỗi giả lập CRM_UNAVAILABLE trên Simulator. Lúc này CRM trả lỗi HTTP 503.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
 active_profile  |             updated_at             
-----------------+------------------------------------
 CRM_UNAVAILABLE | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên CRM_UNAVAILABLE có hiệu lực ngay.

</details>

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
      "text": "Dear customer",
      "sourceStatus": "FALLBACK"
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

- HTTP 200: dashboard vẫn mở được khi CRM lỗi.
- greeting.text là lời chào chung, sourceStatus FALLBACK: ứng dụng biết đây không phải tên lấy từ CRM.
- Số dư vẫn hiển thị vì Core Banking bình thường.

**Thực tế:**

```http
HTTP 200 OK

{
  "data": {
    "greeting": {
      "text": "Dear customer",
      "sourceStatus": "FALLBACK"
    },
    "account": {
      "accountId": "ACC-000001",
      "balanceStatus": "AVAILABLE",
      "availableBalance": 25000000,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "9e86a28c-807c-4db9-91cb-1c00b4da949c",
    "timestamp": "2026-12-08T07:44:57.905303Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được ở Thời điểm 2</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '9e86a28c-807c-4db9-91cb-1c00b4da949c' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
    call_name     | result_status |            recorded_at             
------------------+---------------+------------------------------------
 CRM_GET          | UNAVAILABLE   | <thời điểm CRM nhận lệnh>
 CORE_BALANCE_GET | SUCCESS       | <thời điểm Core Banking nhận lệnh>
(2 rows)
```

**Giải thích:**

- Chỉ có một dòng CRM_GET: BFF gọi CRM đúng một lần, không gọi lại.
- CORE_BALANCE_GET vẫn được gọi sau khi CRM lỗi.

</details>


### Thời điểm 3 · Core Banking không trả được số dư


Script bật lỗi giả lập CORE_BALANCE_UNAVAILABLE trên Simulator. Lúc này Core Banking trả lỗi HTTP 503 khi được hỏi số dư.


<details>
<summary><b>Hướng dẫn xác minh: lỗi giả lập đang bật ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT active_profile, updated_at FROM simulator_fault_profile WHERE profile_key = 'ACTIVE'"
```

**Kỳ vọng:**

```text
      active_profile      |             updated_at             
--------------------------+------------------------------------
 CORE_BALANCE_UNAVAILABLE | <thời điểm script bật lỗi giả lập>
(1 row)
```

**Giải thích:**

- Simulator đọc active_profile mỗi khi nhận một lệnh, nên CORE_BALANCE_UNAVAILABLE có hiệu lực ngay.

</details>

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
      "balanceStatus": "UNAVAILABLE",
      "availableBalance": null,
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

- HTTP 200: dashboard vẫn mở được khi không lấy được số dư.
- availableBalance null, balanceStatus UNAVAILABLE: BFF không đoán số dư và không trả 0.
- Tên khách hàng vẫn hiển thị vì CRM bình thường.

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
      "balanceStatus": "UNAVAILABLE",
      "availableBalance": null,
      "currency": "VND"
    }
  },
  "meta": {
    "correlationId": "6ee67461-95e8-46a4-a3ba-ebc9d1f11d7d",
    "timestamp": "2026-12-08T07:44:59.740744Z"
  }
}
```

**Khớp Kỳ vọng => Đạt**


<details>
<summary><b>Hướng dẫn xác minh: các lệnh Simulator nhận được ở Thời điểm 3</b></summary>

**Chạy từ thư mục gốc repo:**

```bash
scripts/demo/sql.sh simulator "SELECT call_name, result_status, recorded_at FROM simulator_call_journal WHERE correlation_id = '6ee67461-95e8-46a4-a3ba-ebc9d1f11d7d' ORDER BY recorded_at"
```

**Kỳ vọng:**

```text
    call_name     | result_status |            recorded_at             
------------------+---------------+------------------------------------
 CRM_GET          | SUCCESS       | <thời điểm CRM nhận lệnh>
 CORE_BALANCE_GET | UNAVAILABLE   | <thời điểm Core Banking nhận lệnh>
(2 rows)
```

**Giải thích:**

- Chỉ có một dòng CORE_BALANCE_GET: BFF gọi Core Banking đúng một lần, không gọi lại.

</details>


## Sơ đồ tuần tự của demo

```mermaid
sequenceDiagram
    participant Script as Script<br/>(ứng dụng di động)
    participant BFF
    participant Simulator as Simulator<br/>(CRM, Core Banking)
    Note over Script,Simulator: Thời điểm 1 · Cả hai hệ thống hoạt động bình thường
    Script ->> BFF: Mở dashboard
    BFF ->> Simulator: Lấy thông tin khách hàng (CRM_GET)
    Simulator -->> BFF: Tên khách hàng
    BFF ->> Simulator: Lấy số dư (CORE_BALANCE_GET)
    Simulator -->> BFF: Số dư 25.000.000 VND
    BFF -->> Script: 200, AVAILABLE
    Note over Script,Simulator: Thời điểm 2 · CRM gặp lỗi
    Script ->> Simulator: Bật lỗi giả lập CRM_UNAVAILABLE
    Script ->> BFF: Mở dashboard
    BFF ->> Simulator: Lấy thông tin khách hàng (CRM_GET)
    Simulator -->> BFF: Lỗi 503
    BFF ->> Simulator: Lấy số dư (CORE_BALANCE_GET)
    Simulator -->> BFF: Số dư 25.000.000 VND
    BFF -->> Script: 200, lời chào FALLBACK
    Note over Script,Simulator: Thời điểm 3 · Core Banking không trả được số dư
    Script ->> Simulator: Bật lỗi giả lập CORE_BALANCE_UNAVAILABLE
    Script ->> BFF: Mở dashboard
    BFF ->> Simulator: Lấy thông tin khách hàng (CRM_GET)
    Simulator -->> BFF: Tên khách hàng
    BFF ->> Simulator: Lấy số dư (CORE_BALANCE_GET)
    Simulator -->> BFF: Lỗi 503
    BFF -->> Script: 200, số dư UNAVAILABLE
```


## Kết luận


**Đối chiếu với phần Xử lý đúng (kỳ vọng)**

- Dashboard vẫn trả về HTTP 200, phần dữ liệu lấy được vẫn hiển thị.
  - Bằng chứng: response ở Thời điểm 2 và Thời điểm 3.
- CRM lỗi: BFF trả lời chào chung "Dear customer" và đánh dấu sourceStatus FALLBACK.
  - Bằng chứng: response ở Thời điểm 2.
- Core Banking không trả được số dư: availableBalance là null với balanceStatus UNAVAILABLE, không phải 0.
  - Bằng chứng: response ở Thời điểm 3.
- Trong một lần mở dashboard, BFF chỉ gọi hệ thống đang lỗi đúng một lần.
  - Bằng chứng: xác minh nhật ký của Simulator ở Thời điểm 2 và Thời điểm 3.


Script dừng ngay ở kết luận Không đạt đầu tiên, nên khi in tới đây thì mọi kỳ vọng ở trên đều Đạt.


Script cũng đã tự động chạy kiểm tra ngầm các khối xác minh. Kết quả: Đạt. Cần xem cụ thể, hãy chạy trực tiếp lệnh trong từng khối.

