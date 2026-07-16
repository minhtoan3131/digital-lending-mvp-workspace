# Evidence — VS-02 Balance Unavailable Fallback

## Thông tin snapshot

- Commit implementation: `160301829874bc8d509f3425c29baed1733d7b4a`
- Branch: `main`
- Ngày thu thập evidence: `2026-07-16`
- Môi trường: môi trường local trên macOS, gồm BFF và External Systems Simulator
- Kịch bản: `FUN-003 — Core Balance unavailable fallback`
- Simulator fault profile được sử dụng trong kịch bản: `CORE_BALANCE_UNAVAILABLE`
- Simulator profile sau khi kịch bản kết thúc: `NONE`
- Correlation ID: `ae80b37b-7e3b-4102-9cef-bb30935db73d`

Commit implementation xác định trạng thái source code đã được kiểm chứng bởi package evidence này. Đây là commit trước khi các file evidence được commit, nhằm tránh việc README phải tự tham chiếu đến chính commit chứa nó.

## Phạm vi evidence

Package này chứa evidence cho:

- Maven verification của BFF thành công;
- Maven verification của Simulator thành công;
- architecture test của BFF và Simulator thành công;
- kịch bản service integration đại diện FUN-003;
- Dashboard response khi Core Balance unavailable;
- số lần gọi và result status của CRM và Core Balance;
- sự lan truyền correlation ID từ response đến cả hai Simulator journal record;
- việc dọn dẹp Simulator fault profile sau khi kịch bản kết thúc.

Package này không chứa evidence riêng cho:

- các lần chạy regression của VS-01 happy path hoặc CRM fallback;
- sensitive-data scan tự động trên thư mục evidence;
- danh sách file Git thay đổi trong VS-02;
- dependency scan hoặc forbidden-pattern scan bổ sung ngoài architecture test;
- timeout, tài khoản blocked hoặc closed, currency không được hỗ trợ, response malformed hoặc trường hợp CRM và Core cùng unavailable ở mức service integration.

Không được suy luận rằng các kiểm tra đã lược bỏ ở trên đã hoàn thành chỉ dựa vào README này. Một số nhóm provider result được bao phủ bởi automated test trong Maven verification log, nhưng không được lưu thành service-integration evidence riêng trong package này.

## Automated verification

Hai ứng dụng được kiểm chứng bằng các lệnh:

```bash
cd lending-bff-gateway
./mvnw verify

cd ../external-systems-simulator
./mvnw verify
```

Kết quả:

- BFF: `BUILD SUCCESS` — xem `bff-verify.log`.
- Simulator: `BUILD SUCCESS` — xem `simulator-verify.log`.
- BFF architecture test: 10 test, 0 failure, 0 error — xem `scope-review.txt`.
- Simulator architecture test: 16 test, 0 failure, 0 error — xem `scope-review.txt`.

`scope-review.txt` chỉ chứa kết quả chạy hai architecture test. File này không chứa Git diff review hoặc source scan bổ sung.

## FUN-003 — Core Balance unavailable fallback

Kịch bản được chạy bằng lệnh:

```bash
./scripts/test-vs-02-balance-unavailable.sh
```

Success marker đã lưu là:

```text
VS_02_BALANCE_UNAVAILABLE_OK correlationId=ae80b37b-7e3b-4102-9cef-bb30935db73d CRM_GET=1 CORE_BALANCE_GET=1
```

Xem `balance-unavailable-run.txt` để kiểm tra success marker và Dashboard response đã thu thập.

### Public response

`balance-unavailable-response.json` thể hiện:

- greeting text: `Chào Nguyễn Văn A`;
- greeting source status: `AVAILABLE`;
- account ID: `ACC-000001`;
- balance status: `UNAVAILABLE`;
- trường `availableBalance` tồn tại và có giá trị `null`, không bị biểu diễn sai thành số dư 0 giả;
- currency: `VND`;
- correlation ID: `ae80b37b-7e3b-4102-9cef-bb30935db73d`;
- response đã lưu không có top-level error envelope hoặc raw provider error detail.

### Simulator journal

`balance-unavailable-journal.txt` chứa đúng hai record của kịch bản:

| Lời gọi | Số lần | Result status | Correlation ID |
|---|---:|---|---|
| `CRM_GET` | 1 | `SUCCESS` | `ae80b37b-7e3b-4102-9cef-bb30935db73d` |
| `CORE_BALANCE_GET` | 1 | `UNAVAILABLE` | `ae80b37b-7e3b-4102-9cef-bb30935db73d` |

Response và cả hai journal entry sử dụng cùng một correlation ID.

### Dọn dẹp fault profile

`profile-after-run.txt` ghi nhận:

```text
activeProfile=NONE
description=No simulator fault profile is active.
SIMULATOR_PROFILE_SHOW_OK
```

Kết quả này xác nhận fault profile không bị để lại ở trạng thái active sau FUN-003.

## Diễn giải về bảo mật

Public response đã lưu không chứa Bearer token, JWT, service credential, provider hostname, exception class hoặc raw Core error body. Journal chỉ chứa metadata của lời gọi và thông tin mô tả kịch bản.

Tuy nhiên, package này không có file `sensitive-data-scan.txt` riêng. Vì vậy, README chỉ ghi nhận những gì có thể kiểm tra trực tiếp trong response và journal đã lưu; README không tuyên bố rằng một automated scan trên toàn bộ artifact đã được lưu lại.

## Danh sách file

| File | Mục đích |
|---|---|
| `README.md` | Lập chỉ mục và diễn giải các evidence thực sự đang có |
| `bff-verify.log` | Toàn bộ output Maven verification của BFF |
| `simulator-verify.log` | Toàn bộ output Maven verification của Simulator |
| `scope-review.txt` | Output architecture test của BFF và Simulator |
| `balance-unavailable-run.txt` | FUN-003 success marker và Dashboard response đã thu thập |
| `balance-unavailable-response.json` | Public Dashboard response đã được tách riêng |
| `balance-unavailable-journal.txt` | CRM và Core Balance journal record của kịch bản |
| `profile-after-run.txt` | Trạng thái Simulator profile sau kịch bản |

## Kết luận review

Các evidence hiện có chứng minh behavior đại diện của VS-02: khi CRM thành công nhưng Core Balance unavailable, Dashboard vẫn trả về greeting và account identity, đồng thời biểu diễn balance bằng `UNAVAILABLE`, `availableBalance=null` và `currency=VND`. Evidence cũng chứng minh có một lời gọi CRM, một lời gọi Core Balance, correlation ID nhất quán và fault profile đã được dọn dẹp.

