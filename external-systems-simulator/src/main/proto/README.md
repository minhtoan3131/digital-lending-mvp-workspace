# Proto Sources

Hợp đồng gRPC của hai hệ thống mà Simulator giả lập:

| File | Service | Hàm | Saga dùng để |
|---|---|---|---|
| `underwriting_rule_v1.proto` | `DecisionRuleService` | `Evaluate` | chạy rule engine thẩm định |
| `fee_posting_v1.proto` | `FeePostingService` | `CollectFee`, `RefundFee` | thu phí và hoàn phí |

Saga gọi hai service này, nên `lending-saga-orchestrator/src/main/proto/` giữ bản sao của cùng hai file. Repo không có module dùng chung, vì vậy khi sửa file ở đây phải sửa file cùng tên bên Saga cho khớp. Hai bản chỉ được khác nhau ở dòng `option java_package`, vì mỗi ứng dụng sinh code vào package của mình.
