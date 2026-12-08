# Digital Lending: API Gateway, Omnichannel BFF và Saga giải ngân

[![CI](https://github.com/minhtoan7868/digital-lending-mvp-workspace/actions/workflows/ci.yml/badge.svg)](https://github.com/minhtoan7868/digital-lending-mvp-workspace/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Keycloak 26](https://img.shields.io/badge/Keycloak-26-4D4D4D?logo=keycloak&logoColor=white)
![Docker Compose](https://img.shields.io/badge/Docker_Compose-local-2496ED?logo=docker&logoColor=white)
[![Demo](https://img.shields.io/badge/Demo-8_b%C3%A1o_c%C3%A1o-0A7EA4)](https://minhtoan7868.github.io/digital-lending-mvp-workspace/)

Digital Lending là dự án backend Java cá nhân cho quy trình vay tiêu dùng số: khách xem dashboard, tải chứng từ, nộp hồ sơ, chờ thẩm định, ký hợp đồng bằng OTP và nhận giải ngân.

| Phạm vi | Thành phần |
|---|---|
| **Trọng tâm** | **Cổng API cho ứng dụng di động** (`lending-bff-gateway`)<br>Xác thực khách, kiểm tra request, gộp dữ liệu dashboard, chuyển thao tác hồ sơ sang bộ điều phối.<br><br>**Bộ điều phối hồ sơ vay** (`lending-saga-orchestrator`)<br>Giữ trạng thái hồ sơ, điều phối thẩm định, ký hợp đồng và giải ngân. |
| **Giả lập** | **Bộ giả lập hệ thống bên ngoài** (`external-systems-simulator`)<br>Đóng vai CRM, kho chứng từ, AML, CIC, eKYC, rule engine, dịch vụ phí, Core Banking. Trả dữ liệu mẫu, chặn lệnh trùng và bật lỗi theo ý muốn để kiểm tra backend; không chứa nghiệp vụ thật. |
| **Dùng sẵn** | **Keycloak** cấp và xác thực token, **PostgreSQL** lưu dữ liệu. Cả hai chạy bằng Docker Compose. |
| **Ngoài phạm vi** | Ứng dụng di động, giao diện cho nhân viên vận hành, kết nối tới hệ thống thật. |

Mục tiêu là thực hành thiết kế, triển khai và kiểm chứng một backend phân tán. Nghiệp vụ cho vay đặt ra những yêu cầu cụ thể để đo thiết kế: request gửi lại không được tạo giao dịch thứ hai, nhiều worker không được xử lý trùng một việc, và trạng thái hồ sơ phải phản ánh đúng những gì đã xảy ra với tiền của khách, kể cả khi hệ thống đối tác lỗi hoặc trả lời muộn.

## Hai kết quả demo giải ngân

Hai tình huống khó nhất nằm ở bước giải ngân: Core Banking đã chuyển tiền nhưng trả lời muộn, và Core Banking từ chối chuyển tiền sau khi phí đã thu.

- **Core Banking chuyển tiền nhưng trả lời quá chậm.** Nhật ký Simulator ghi một lệnh chuyển tiền và một lần tra trạng thái với cùng mã thao tác. Saga hoàn tất giao dịch sau khi Core xác nhận. [Xem kết luận demo](docs/demo/06-core-unknown-outcome-recovery.md#kết-luận)
- **Core Banking từ chối sau khi Saga đã thu phí.** Nhật ký Simulator ghi một lần thu và một lần hoàn đúng khoản phí đó. Hồ sơ chỉ chuyển sang `DISBURSEMENT_FAILED` sau khi có xác nhận hoàn phí. [Xem kết luận demo](docs/demo/07-core-rejection-fee-refund.md#kết-luận)

## Điểm kỹ thuật nổi bật

| Chủ đề | Tóm tắt |
|---|---|
| [Idempotency](docs/highlights/idempotency.md) | Khi cùng khách gửi lại lệnh nộp hồ sơ hoặc xác nhận giải ngân với cùng khóa và nội dung, Saga trả kết quả đã lưu. Khi thử lại việc thu hoặc hoàn phí, worker dùng lại mã thao tác đã lưu để Simulator nhận ra lệnh trùng. [Demo gửi song song](docs/demo/02-idempotent-submit.md#kết-luận) |
| [Xử lý tranh chấp](docs/highlights/concurrency-control.md) | Worker dùng `FOR UPDATE SKIP LOCKED` để nhận việc. Khi hết lease (thời hạn giữ việc), worker khác có thể nhận lại. Lệnh `UPDATE` kiểm tra phiên bản và lease để chặn kết quả từ worker đã mất quyền giữ việc. [Các test nhận việc và ghi kết quả](docs/highlights/concurrency-control.md#bằng-chứng) |
| [Không đoán khi không biết](docs/highlights/unknown-outcome.md) | Nếu lệnh chuyển tiền hết thời gian chờ, các lượt xử lý sau chỉ tra trạng thái theo mã đã lưu. Nếu quá hạn mà kết quả vẫn chưa rõ, Saga giữ hồ sơ ở `DISBURSING`, gắn cờ chờ người vận hành và dừng xử lý tự động giao dịch đó. [Test phục hồi và quá hạn](docs/highlights/unknown-outcome.md#bằng-chứng) |
| [Saga bù trừ](docs/highlights/saga-compensation.md) | Sau khi phí đã thu và Core xác nhận từ chối chuyển tiền, Saga hoàn phí. Chỉ khi dịch vụ phí xác nhận đã hoàn, Saga mới ghi hồ sơ `DISBURSEMENT_FAILED`. |
| [Dữ liệu tự bảo vệ](docs/highlights/data-invariants.md) | PostgreSQL dùng `CHECK` và `UNIQUE` để bảo vệ các ràng buộc đã khai báo. Các lệnh `UPDATE` có điều kiện bảo vệ bước chuyển trạng thái và quyền ghi của worker. |
| [Bảo mật và audit](docs/highlights/security-audit.md) | Saga kiểm tra quyền sở hữu hồ sơ. Khách truy cập hồ sơ của người khác nhận `404` như khi hồ sơ không tồn tại. Saga ghi audit cho các vi phạm được quy định, như sai chủ hồ sơ hoặc sửa số tiền đã duyệt. |
| [Kiến trúc được kiểm tra tự động](docs/highlights/architecture-rules.md) | ArchUnit kiểm tra hướng phụ thuộc và các annotation ở lúc build. Khi chạy, lớp điều phối giải ngân cũng kiểm tra rằng lời gọi ra ngoài bắt đầu bên ngoài transaction. |
| [Kiểm thử bằng lỗi có chủ đích](docs/highlights/fault-injection.md) | Simulator bật 9 loại lỗi theo ý muốn để kiểm tra từng phản ứng. Trong kịch bản Core không trả được số dư, dashboard trả `availableBalance` là `null` và `balanceStatus` là `UNAVAILABLE`. Khi CIC hết thời gian chờ, hồ sơ chuyển sang `MANUAL_REVIEW`. |

Sơ đồ cho thấy các điểm này nằm ở đâu trong luồng giải ngân: [docs/highlights](docs/highlights/README.md).

## Quy mô kiểm chứng

| | BFF | Saga | Simulator | Tổng |
|---|---|---|---|---|
| Test method (`@Test`, `@ParameterizedTest`) | 212 | 699 | 221 | 1.132 |
| File integration test (`*IT.java`) | 24 | 62 | 38 | 124 |
| Luật ArchUnit | 18 | 56 | 19 | 93 |

Integration test của Saga và Simulator chạy trên PostgreSQL thật bằng Testcontainers. Database của Saga có hơn 60 ràng buộc `CHECK` để chặn các trạng thái không thể có. 8 demo chạy với cả ba ứng dụng, mỗi demo có báo cáo kết quả và câu truy vấn để tự đối chiếu.

## Kiến trúc

```mermaid
flowchart TD
    App["Ứng dụng di động<br/>(client)"] -->|REST + JWT khách| BFF["lending-bff-gateway<br/>:8080"]
    BFF -->|REST + JWT dịch vụ| Saga["lending-saga-orchestrator<br/>:8081"]
    BFF -->|REST + JWT dịch vụ| Sim["external-systems-simulator<br/>:8082 / gRPC :9092"]
    Saga -->|REST + gRPC + JWT dịch vụ| Sim
    Saga --> SagaDB[("saga_db")]
    Sim --> SimDB[("simulator_db")]
    App -.->|đăng nhập, lấy JWT khách| KC["Keycloak<br/>:8446"]
    BFF -.->|lấy token dịch vụ| KC
    Saga -.->|lấy token dịch vụ| KC
```

Mọi lời gọi giữa các ứng dụng đều mang JWT do Keycloak cấp. BFF và Saga lấy token dịch vụ (client credentials) với scope riêng cho từng nơi nhận.

Repository chứa **ba ứng dụng Spring Boot độc lập**. Mỗi ứng dụng có `pom.xml`, Maven Wrapper, bộ test và cấu hình chạy riêng; không có `pom.xml` cha và không có thư viện dùng chung. Thư mục gốc tập hợp tài liệu, script và cấu hình hạ tầng local. Các ứng dụng build và chạy riêng, giao tiếp qua hợp đồng REST hoặc gRPC.

| Ứng dụng | Tên gọi | Vai trò |
|---|---|---|
| [`lending-bff-gateway`](lending-bff-gateway) | BFF | Cửa vào duy nhất của ứng dụng di động. Xác thực JWT, kiểm tra request, gộp dữ liệu dashboard từ CRM và Core Banking (vẫn trả phần dữ liệu còn lấy được khi CRM hoặc Core Banking lỗi), tải chứng từ lên kho chứng từ và chuyển các thao tác hồ sơ vay sang Saga. Không có database. |
| [`lending-saga-orchestrator`](lending-saga-orchestrator) | Saga | Giữ trạng thái hồ sơ vay và điều phối các bước nhiều hệ thống: thẩm định (AML, CIC, eKYC, rule engine), ký hợp đồng bằng OTP, giải ngân (thu phí, chuyển tiền, hoàn phí). Các bước chạy bằng worker nền trên PostgreSQL. |
| [`external-systems-simulator`](external-systems-simulator) | Simulator | Đóng vai các hệ thống bên ngoài: CRM, kho chứng từ, AML, CIC, eKYC, rule engine, dịch vụ phí và Core Banking. Có database riêng, ghi lại mọi lệnh gọi nhận được, và bật được lỗi giả lập (trả lỗi, từ chối, trả lời quá chậm) để kiểm tra cách BFF và Saga xử lý. |

BFF và Saga chia theo kiến trúc hexagonal (tách nghiệp vụ khỏi web, database và client gọi ra ngoài). Simulator chia theo từng hệ thống giả lập, các hệ thống không phụ thuộc nhau. Ranh giới giữa các tầng được kiểm tra bằng test ArchUnit, xem [Kiến trúc được kiểm tra tự động](docs/highlights/architecture-rules.md).

Xem [kiến trúc chi tiết](docs/architecture.md) để theo dõi các luồng chính và vòng đời hồ sơ. Xem [các quyết định thiết kế](docs/decisions.md) để hiểu lý do chọn cách xử lý và các đánh đổi.

## Công nghệ

| Nhóm | Công nghệ | Dùng để |
|---|---|---|
| Nền tảng | Java 21, Spring Boot 3.5 | Ba ứng dụng độc lập, build riêng bằng Maven Wrapper |
| Web | Spring MVC, virtual thread | Code tuần tự, dễ đọc mà vẫn chờ được nhiều lời gọi mạng ([vì sao không dùng WebFlux](docs/decisions.md#2-bff-là-ứng-dụng-spring-mvc-chạy-virtual-thread)) |
| Giao tiếp | REST, gRPC (Protocol Buffers) | REST cho CRM, DMS, AML, CIC, eKYC, Core Banking; gRPC cho dịch vụ phí và rule engine |
| Bảo mật | Spring Security (OAuth2 resource server), Keycloak 26 | Xác thực JWT của khách hàng, nhân viên và dịch vụ; token dịch vụ cấp qua client credentials |
| Dữ liệu | PostgreSQL 16, Spring Data JPA, Flyway | Lưu trạng thái Saga và Simulator; schema và ràng buộc `CHECK`, `UNIQUE` quản lý bằng migration |
| Kiểm thử | JUnit 5, Testcontainers, MockWebServer, ArchUnit | Integration test trên PostgreSQL thật; giả lập HTTP trong test; ranh giới kiến trúc viết thành test |
| Môi trường local | Docker Compose, Bash | Chạy PostgreSQL và Keycloak; script khởi động, build và demo |

## Chạy trên máy

Cần có Docker, JDK 21, `curl`, `jq`, `uuidgen`. Các script chạy được với Bash 3.2 có sẵn trên macOS.

Tạo file cấu hình local:

```bash
cp .env.local.example .env.local && chmod 600 .env.local
```

Khởi động PostgreSQL và Keycloak:

```bash
scripts/local/start-infra.sh
```

Kiểm tra hạ tầng đã sẵn sàng:

```bash
scripts/local/check-infra.sh
```

Khởi động ba ứng dụng:

```bash
scripts/local/start-apps.sh
```

Chạy demo hành trình vay trọn vẹn:

```bash
scripts/demo/00-full-journey.sh
```

Tắt ứng dụng và hạ tầng (dữ liệu được giữ lại):

```bash
scripts/local/stop-apps.sh
```

```bash
scripts/local/stop-infra.sh
```

Mô tả đầy đủ các script ở [scripts/README.md](scripts/README.md).

## Demo

[Xem mục lục 8 báo cáo demo trên GitHub Pages](https://minhtoan7868.github.io/digital-lending-mvp-workspace/)

Mỗi demo gọi API công khai của BFF như ứng dụng di động, tự kiểm tra kết quả và tạo báo cáo HTML. Cùng một lần chạy được lưu thành hai bản: báo cáo HTML trên GitHub Pages và bản Markdown trong [docs/demo](docs/demo) để đọc ngay trên GitHub.

| Demo | Nội dung | Markdown |
|---|---|---|
| [00](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-00.html) | Hành trình vay trọn vẹn: từ mở ứng dụng đến nhận tiền | [00-full-journey.md](docs/demo/00-full-journey.md) |
| [01](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-01.html) | Dashboard khi CRM hoặc Core Banking gặp lỗi | [01-dashboard-degradation.md](docs/demo/01-dashboard-degradation.md) |
| [02](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-02.html) | Gửi lại request nộp hồ sơ, kể cả gửi song song | [02-idempotent-submit.md](docs/demo/02-idempotent-submit.md) |
| [03](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-03.html) | Thẩm định: duyệt, từ chối, chuyển xét duyệt thủ công | [03-underwriting-outcomes.md](docs/demo/03-underwriting-outcomes.md) |
| [04](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-04.html) | Ký hợp đồng: đúng chủ hồ sơ, đúng trạng thái, đúng OTP | [04-contract-signing-security.md](docs/demo/04-contract-signing-security.md) |
| [05](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-05.html) | Giải ngân: thu phí trước, chuyển tiền sau | [05-disbursement.md](docs/demo/05-disbursement.md) |
| [06](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-06.html) | Core Banking trả lời quá chậm | [06-core-unknown-outcome-recovery.md](docs/demo/06-core-unknown-outcome-recovery.md) |
| [07](https://minhtoan7868.github.io/digital-lending-mvp-workspace/demo-07.html) | Core Banking từ chối chuyển tiền và hoàn phí | [07-core-rejection-fee-refund.md](docs/demo/07-core-rejection-fee-refund.md) |

Ở các bước có dữ liệu cần đối chiếu, báo cáo kèm câu truy vấn database của Saga hoặc Simulator.

## Test

Unit test (`*Test`) của một ứng dụng:

```bash
scripts/build/mvn-test.sh saga
```

Unit test và integration test (`*IT`):

```bash
scripts/build/mvn-verify.sh saga
```

Integration test của Saga và Simulator dùng Testcontainers nên cần Docker; của BFF thì không. Integration test của Saga còn cần Keycloak local đang chạy (`scripts/local/start-infra.sh`). Thay `saga` bằng `bff` hoặc `simulator` cho hai ứng dụng còn lại. Chi tiết ở [scripts/build/README.md](scripts/build/README.md).

Trên GitHub, [workflow CI](.github/workflows/ci.yml) chạy unit test và integration test của cả ba ứng dụng ở mỗi lần push lên `main` và mỗi pull request. Riêng job của Saga khởi động PostgreSQL và Keycloak bằng `compose.yaml` trước khi chạy test.

## Cấu trúc thư mục

```text
.
├── lending-bff-gateway/          BFF, cổng 8080
├── lending-saga-orchestrator/    Saga, cổng 8081
├── external-systems-simulator/   Simulator, cổng 8082
├── infrastructure/               Cấu hình Keycloak, PostgreSQL cho môi trường local
├── scripts/                      Chạy hạ tầng, build, demo
├── docs/
│   ├── architecture.md           Kiến trúc và các luồng chính
│   ├── decisions.md              Quyết định thiết kế và đánh đổi
│   ├── highlights/               Các điểm kỹ thuật nổi bật
│   └── demo/                     Output đã ghi sẵn của các demo
├── compose.yaml                  PostgreSQL và Keycloak
└── .env.local.example            Mẫu cấu hình local, chép thành .env.local
```

## Phạm vi

Phạm vi nghiệp vụ tập trung vào một sản phẩm vay tiền mặt (`CONSUMER_CASH_LOAN_V1`) bằng VND, từ nộp hồ sơ đến kết quả giải ngân. Giữ luồng vay trong phạm vi này giúp kiểm chứng sâu hơn các quy tắc về quyền truy cập, trạng thái hồ sơ và xử lý giao dịch khi hệ thống đối tác gặp lỗi.

Các kịch bản chạy trên môi trường local với dữ liệu mẫu. Kết quả về chống trùng, trả lỗi và tra trạng thái dựa trên hợp đồng đang dùng trong Simulator. Khi tích hợp với đối tác thực tế, các giả định đó cần được xác nhận lại. Với giao dịch cần người vận hành, phạm vi kiểm chứng dừng ở việc Saga gắn cờ và ngừng xử lý tự động.

[Giới hạn kiến trúc](docs/architecture.md#giới-hạn-của-kiến-trúc-hiện-tại) · [Những thứ cố ý không làm](docs/decisions.md#những-thứ-cố-ý-không-làm) · [Giới hạn và bằng chứng theo từng chủ đề](docs/highlights/README.md)
