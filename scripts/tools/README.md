# Công cụ khi phát triển

Dùng khi tự gọi API bằng tay hoặc tự dựng một tình huống lỗi. Bộ demo trong `scripts/demo/` không
gọi các script này: nó tự làm những việc tương tự.

| Script | Làm gì |
|---|---|
| `get-token.sh customer\|operator\|service\|saga-service [--raw]` | Lấy access token từ Keycloak local. `--raw` chỉ in token, tiện gán vào biến. |
| `simulator-profile.sh show\|set <PROFILE>\|reset` | Xem hoặc đổi lỗi giả lập đang bật trong Simulator (ví dụ `CRM_UNAVAILABLE`, `CORE_UNKNOWN_OUTCOME`). Danh sách lỗi nằm trong enum `SimulatorFaultProfile`. |
| `simulator-journal.sh list [--correlation-id ID \| --operation-id ID] \| reset` | Xem các lệnh gọi mà Simulator đã nhận, hoặc xóa toàn bộ journal. |

Ví dụ gọi BFF bằng tay:

```bash
TOKEN="$(scripts/tools/get-token.sh customer --raw)"
curl -s -H "Authorization: Bearer ${TOKEN}" http://127.0.0.1:8080/api/v1/dashboard | jq
```

Sau khi bật lỗi giả lập bằng `simulator-profile.sh set`, nhớ tắt lại bằng `simulator-profile.sh reset`.
