# Demo

Mỗi script gọi API công khai của BFF giống như ứng dụng di động, tự kiểm tra kết quả, rồi tạo
báo cáo HTML ghi lại request, response và kết luận. Output đã ghi sẵn của từng demo nằm trong [`docs/demo/`](../../docs/demo/) (Markdown), và bản báo cáo HTML của cùng lần chạy được đăng ở [GitHub Pages](https://minhtoan7868.github.io/digital-lending-mvp-workspace/).

| Script | Nội dung |
|---|---|
| `00-full-journey.sh` | Hành trình vay trọn vẹn: dashboard, upload chứng từ, nộp hồ sơ, thẩm định, ký hợp đồng, giải ngân |
| `01-dashboard-degradation.sh` | Dashboard vẫn trả về khi CRM hoặc Core Banking lỗi |
| `02-idempotent-submit.sh` | Gửi lại request nộp hồ sơ không tạo hồ sơ thứ hai, kể cả khi gửi song song |
| `03-underwriting-outcomes.sh` | Thẩm định: duyệt, từ chối, chuyển xét duyệt thủ công |
| `04-contract-signing-security.sh` | Ký hợp đồng: chỉ chủ hồ sơ, đúng OTP, đúng trạng thái; audit bảo mật |
| `05-disbursement.sh` | Giải ngân: thu phí trước, chuyển tiền sau; phí bị từ chối hoặc tạm lỗi |
| `06-core-unknown-outcome-recovery.sh` | Core Banking trả lời quá chậm: không chuyển tiền hai lần |
| `07-core-rejection-fee-refund.sh` | Core Banking từ chối chuyển tiền: hoàn phí trước khi báo giải ngân thất bại |

Hai script hỗ trợ:

| Script | Làm gì |
|---|---|
| `sql.sh saga\|simulator "SELECT ..."` | Chạy một câu truy vấn **chỉ đọc** trên database local và in kết quả như psql. Mọi lệnh ghi (INSERT, UPDATE, DELETE) đều bị từ chối. |
| `cleanup.sh RUN_ID... \| --all \| --list` | Xóa dữ liệu mà các lần chạy demo đã tạo và giữ lại. |

## Cách chạy

Cần khởi động hạ tầng và ứng dụng trước (xem [`../local/`](../local/)). Sau đó chạy bất kỳ script
nào, theo thứ tự nào cũng được:

```bash
scripts/demo/06-core-unknown-outcome-recovery.sh
```

Terminal chỉ hiện thông báo tiến trình, kết quả (Đạt hoặc Không đạt) và ở cuối là đường link
`file://...` tới **báo cáo HTML** của lần chạy. Nội dung chi tiết nằm trong báo cáo. Giữ phím
Command rồi nhấn vào link (hoặc dùng cách mở link của terminal đang dùng). Báo cáo được lưu trong
`.local/demo-reports/`, ví dụ:

```bash
open .local/demo-reports/06-20261130-222325.html
```

Báo cáo là một file duy nhất, không cần server hay mạng, trình bày từ trên xuống như một tài liệu.
Phần giải thích cách đọc và các khối xác minh được thu gọn, nhấn vào để mở.
Giao diện lấy từ [`report/template.html`](report/template.html).

Tùy chọn của mọi script demo:

| Tùy chọn | Ý nghĩa |
|---|---|
| `--report FILE` | Nơi ghi báo cáo HTML. Mặc định: `.local/demo-reports/<ID lần chạy>.html`. |
| `--record FILE` | Ghi thêm nội dung chi tiết của lần chạy thành Markdown vào `FILE` (ghi đè). |
| `--no-color` | In thông báo trên terminal không màu. |
| `--cleanup` | Xóa dữ liệu của lần chạy ngay khi demo kết thúc thành công, thay vì giữ lại. |

## Tự kiểm chứng kết quả

Sau mỗi thao tác (gửi dữ liệu, bật lỗi giả lập, chuẩn bị hồ sơ), demo đưa ra khối
**Hướng dẫn xác minh** gồm:

- câu lệnh truy vấn database, có sẵn ID của lần chạy, ví dụ:
  `scripts/demo/sql.sh simulator "SELECT call_name, operation_id ... WHERE correlation_id = '...'"`;
- kết quả kỳ vọng và giải thích.

Khối này để người đọc tự chạy, nên không in kết quả thực tế. Script vẫn chạy ngầm cùng câu lệnh và
dừng nếu kết quả lệch kỳ vọng.

- **Nguồn đối chứng độc lập.** Các hệ thống bên ngoài (Core Banking, dịch vụ thu phí, DMS...) do
  Simulator đóng vai. Simulator có database riêng và ghi lại mọi lệnh gọi nó nhận được (journal).
  Vì vậy, có thể kiểm tra hành vi của Saga từ phía bên kia, không cần tin vào dữ liệu Saga tự ghi.
- **Trạng thái tạm thời.** Có những trạng thái chỉ tồn tại vài giây, ví dụ lỗi giả lập đang bật ở
  demo 01, 03, 04, 05, 06 và 07, hồ sơ `APPROVED` trước khi giải ngân ở demo 00, giao dịch `INIT` và
  hồ sơ `DISBURSING` ở demo 05, hoặc `CORE_TIMEOUT_UNKNOWN` và `DISBURSING` ở demo 06. Chạy lại
  lệnh sau khi demo kết thúc sẽ thấy trạng thái mới hơn, không còn giống kết quả kỳ vọng. Lỗi giả
  lập được đặt về `NONE` khi demo kết thúc.
- Output ghi sẵn trong `docs/demo/` mang ID của lần chạy lúc ghi. Các ID đó không có trong
  database của bạn, nên muốn tự đối chiếu, hãy tự chạy demo để có ID của riêng bạn.

## Khi demo dừng vì kết quả lệch kỳ vọng

1. Mở báo cáo HTML của lần chạy và tìm bước đầu tiên được đánh dấu **Không đạt**. Đọc phần
   **Kỳ vọng**, **Thực tế** và **Hướng dẫn xác minh** để xác định lệch ở phản hồi API, trạng thái
   hồ sơ hay lời gọi sang hệ thống đối tác.
2. Lấy `correlationId` của bước đang kiểm tra từ báo cáo. Với bước có gọi hệ thống đối tác,
   tra nhật ký Simulator để biết bên nhận đã thấy lời gọi nào. Thay `ID_CUA_BUOC` bằng ID
   trong báo cáo.

   ```bash
   scripts/tools/simulator-journal.sh list --correlation-id ID_CUA_BUOC
   ```

3. Đối chiếu nhật ký đó với log trong `.local/app-logs/` và các truy vấn database ở bước xác minh.
   Nếu bước kiểm tra liên quan đến trạng thái tạm thời, dùng kết quả ghi trong báo cáo làm mốc.
   Khi demo dừng vì xác minh thất bại, dữ liệu của lần chạy được giữ lại để điều tra.

Xem [cách đọc nhật ký Simulator](../tools/README.md) và [vị trí log ứng dụng](../local/README.md).

## Dữ liệu của demo và cách dọn (làm thủ công)

**Mặc định, demo giữ lại dữ liệu nó tạo ra** để bạn chạy lại các lệnh kiểm tra. Demo **không tự
xóa**, nên chạy nhiều lần thì dữ liệu sẽ tích lại trong database local cho tới khi bạn dọn.

Mỗi lần chạy có một ID, gồm số thứ tự demo và giờ bắt đầu, ví dụ `06-20261130-202309`. Cuối demo
in sẵn lệnh dọn đúng lần chạy đó:

```text
Dữ liệu của lần chạy này (06-20261130-202309) vẫn còn trong database, để bạn tự chạy lại các lệnh kiểm tra.
Xóa khi không cần nữa:  scripts/demo/cleanup.sh 06-20261130-202309
Xóa mọi lần chạy demo:  scripts/demo/cleanup.sh --all
```

Xem các lần chạy còn giữ dữ liệu:

```bash
scripts/demo/cleanup.sh --list
```

Xóa dữ liệu của mọi lần chạy demo:

```bash
scripts/demo/cleanup.sh --all
```

`cleanup.sh` chỉ xóa đúng dữ liệu của các lần chạy đó. Mỗi lần chạy ghi lại thời điểm bắt đầu, các
khách hàng test đã đăng nhập và các correlation ID đã gửi, lưu trong `.local/demo-runs/<ID>/`
(thư mục này không được đưa vào git). Dựa vào đó, `cleanup.sh` xóa:

- trong database của Saga: hồ sơ vay, thẩm định, giao dịch giải ngân, bản ghi idempotency, audit;
- trong database của Simulator: journal, khoản thu và hoàn phí, giao dịch Core Banking (kể cả `REJECTED`), chứng từ DMS;
- file chứng từ đã upload trên máy.

Dữ liệu không do demo tạo ra không bị đụng tới. Không chạy `cleanup.sh` khi đang có demo chạy.

Nếu xóa thư mục `.local/demo-runs/`, `cleanup.sh` không còn biết dữ liệu nào thuộc demo. Khi đó,
cách duy nhất là xóa toàn bộ dữ liệu local bằng `scripts/local/reset-infra.sh --force`.

## Lưu ý

- **Các script độc lập với nhau.** Mỗi script tự tạo dữ liệu riêng và đặt lỗi giả lập của
  Simulator về `NONE` khi bắt đầu và khi kết thúc.
- **Không chạy hai demo cùng lúc**, và không tự gọi API bằng tay trong lúc demo chạy. Lỗi giả lập
  của Simulator là một công tắc chung: demo này bật thì demo kia cũng bị ảnh hưởng.
- Nếu demo **dừng vì kiểm tra thất bại**, dữ liệu luôn được giữ lại để điều tra, kể cả khi có
  `--cleanup`. Lệnh dọn được in ra cùng thông báo lỗi.
- Thời gian chạy: phần lớn dưới 20 giây. `05-disbursement.sh` mất khoảng 40 giây vì phải chờ worker
  thử lại sau khi hết lease 15 giây.

`lib.sh` chứa các hàm dùng chung của bộ demo, không chạy trực tiếp.
