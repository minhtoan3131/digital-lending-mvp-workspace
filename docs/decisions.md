# Các quyết định thiết kế

Tài liệu này trả lời câu hỏi: **vì sao hệ thống được thiết kế theo hướng này, và đã cân nhắc những hướng nào khác?**

Mỗi quyết định được trình bày theo cùng một khung:

- **Bối cảnh:** vấn đề cần giải quyết.
- **Quyết định:** hướng đã chọn.
- **Đã cân nhắc:** các hướng khác và lý do không chọn.
- **Đánh đổi:** cái giá phải trả cho lựa chọn này.
- **Bằng chứng:** test, demo hoặc tài liệu highlight cho thấy quyết định được thực hiện đúng.

Tài liệu chỉ nói lý do ở mức toàn hệ thống. Cách cài đặt chi tiết của từng kỹ thuật nằm ở [docs/highlights](highlights/README.md). Các thành phần ghép với nhau thế nào được mô tả ở [tài liệu kiến trúc](architecture.md).

## Nguyên tắc chung

Các quyết định bên dưới đều xuất phát từ bốn nguyên tắc:

1. **Mỗi thành phần kỹ thuật phải bảo vệ một luật nghiệp vụ cụ thể.** Một thành phần chỉ được thêm vào khi trả lời được câu hỏi "thiếu nó thì hỏng ở đâu". Không thêm công nghệ chỉ để có mặt trong CV.
2. **Chỉ kết luận khi có bằng chứng.** Với tiền, "chưa rõ" là một trạng thái hợp lệ, không phải một dạng thất bại. Khi không tự kết luận được, hệ thống dừng lại và giao cho người.
3. **Database quyết định cuối cùng.** Trạng thái, thứ tự chuyển trạng thái và việc chống trùng được giữ bằng transaction, ràng buộc và câu `UPDATE` có điều kiện, không chỉ bằng code Java.
4. **Ít hạ tầng nhất có thể.** Toàn hệ thống chỉ cần PostgreSQL và Keycloak. Mỗi thành phần thêm vào là thêm một thứ có thể hỏng và thêm một nguồn dữ liệu phải giữ cho khớp.

## Tóm tắt

| # | Quyết định | Bảo vệ điều gì |
|---|---|---|
| | **Ranh giới hệ thống** | |
| 1 | [Saga là nơi duy nhất giữ trạng thái và ra quyết định nghiệp vụ](#1-saga-là-nơi-duy-nhất-giữ-trạng-thái-và-ra-quyết-định-nghiệp-vụ) | Không có hai nơi quyết định có thể lệch nhau |
| 2 | [BFF là ứng dụng Spring MVC chạy virtual thread](#2-bff-là-ứng-dụng-spring-mvc-chạy-virtual-thread) | Code dễ đọc, dễ debug mà vẫn chờ được nhiều lời gọi mạng |
| 3 | [Mỗi ứng dụng giữ mô hình riêng, chỉ chia sẻ hợp đồng qua mạng](#3-mỗi-ứng-dụng-giữ-mô-hình-riêng-chỉ-chia-sẻ-hợp-đồng-qua-mạng) | Mỗi ứng dụng thay đổi được mà không kéo theo ứng dụng khác |
| 4 | [Mỗi chặng gọi dùng token dịch vụ riêng, token của khách dừng ở BFF](#4-mỗi-chặng-gọi-dùng-token-dịch-vụ-riêng-token-của-khách-dừng-ở-bff) | Token bị lộ không dùng được ở chỗ khác; mỗi ứng dụng chỉ gọi được đúng việc của mình |
| | **Tiền và kết quả chưa rõ** | |
| 5 | [Điều phối giải ngân bằng một bảng trạng thái](#5-điều-phối-giải-ngân-bằng-một-bảng-trạng-thái) | Biết chính xác mỗi giao dịch đang ở bước nào, kể cả sau khi worker chết |
| 6 | [Không gọi hệ thống ngoài khi đang mở transaction](#6-không-gọi-hệ-thống-ngoài-khi-đang-mở-transaction) | Không giữ kết nối database lúc chờ mạng; không ai tưởng rollback hủy được lệnh đã gửi |
| 7 | [Lệnh chuyển tiền được gửi tối đa một lần](#7-lệnh-chuyển-tiền-được-gửi-tối-đa-một-lần) | Khách không bao giờ nhận tiền hai lần |
| 8 | [Thu phí trước, chỉ hoàn phí khi Core từ chối dứt khoát](#8-thu-phí-trước-chỉ-hoàn-phí-khi-core-từ-chối-dứt-khoát) | Khách không mất phí oan, cũng không vừa nhận tiền vừa được hoàn phí |
| 9 | [Không tự kết luận được thì giao cho người](#9-không-tự-kết-luận-được-thì-giao-cho-người) | Không duyệt, từ chối hay báo thất bại dựa trên phỏng đoán |
| 10 | [Dữ liệu chỉ để đọc thì suy giảm từng phần](#10-dữ-liệu-chỉ-để-đọc-thì-suy-giảm-từng-phần) | Một hệ thống ngoài lỗi không làm hỏng cả màn hình; không hiển thị số liệu sai |
| | **Dữ liệu và xử lý nền** | |
| 11 | [Chống gửi trùng tại Saga, trong cùng transaction với dữ liệu nghiệp vụ](#11-chống-gửi-trùng-tại-saga-trong-cùng-transaction-với-dữ-liệu-nghiệp-vụ) | Gửi lại không tạo thêm hồ sơ hay giao dịch |
| 12 | [Worker nhận việc thẳng từ PostgreSQL](#12-worker-nhận-việc-thẳng-từ-postgresql) | Lệnh đã nhận không bị mất; hai worker không làm cùng một việc |
| 13 | [Luật dữ liệu được giữ ở cả Java lẫn database](#13-luật-dữ-liệu-được-giữ-ở-cả-java-lẫn-database) | Không có dòng nào ở trạng thái không thể có, dù ghi từ đâu |
| 14 | [Audit phải ghi được thì mới trả lỗi](#14-audit-phải-ghi-được-thì-mới-trả-lỗi) | Không có lần từ chối nào thiếu dấu vết |
| | **Kiểm chứng** | |
| 15 | [Integration test chạy trên PostgreSQL thật](#15-integration-test-chạy-trên-postgresql-thật) | Kiểm được khóa dòng, ràng buộc và rollback đúng như khi chạy thật |
| 16 | [Một Simulator có trạng thái đóng vai mọi hệ thống ngoài](#16-một-simulator-có-trạng-thái-đóng-vai-mọi-hệ-thống-ngoài) | Đếm được phía nhận đã nhận bao nhiêu lệnh; tạo được lỗi giống lỗi thật |
| 17 | [Ranh giới kiến trúc được viết thành test](#17-ranh-giới-kiến-trúc-được-viết-thành-test) | Ranh giới không bị phá dần qua từng commit |

Cuối tài liệu là [những thứ cố ý không làm](#những-thứ-cố-ý-không-làm) và [các giả định cần xác nhận khi tích hợp hệ thống thật](#giả-định-cần-xác-nhận-khi-tích-hợp-hệ-thống-thật).

---

## Ranh giới hệ thống

### 1. Saga là nơi duy nhất giữ trạng thái và ra quyết định nghiệp vụ

**Bối cảnh.** Ứng dụng di động gọi BFF, BFF gọi Saga. Hai lớp đều có thể kiểm tra quyền, trạng thái hồ sơ và số tiền. Nếu cả hai cùng kiểm tra, sẽ có hai bộ luật phải giữ khớp nhau. Nếu BFF giữ thêm một bản sao hồ sơ để quyết định nhanh hơn, bản sao đó có thể đã cũ khi request tới Saga.

**Quyết định.** Hai ứng dụng chia việc như sau:

| | BFF | Saga |
|---|---|---|
| Database | Không có | `saga_db`, nơi duy nhất lưu hồ sơ vay |
| Kiểm tra | Token khách, scope của endpoint, định dạng request, idempotency key | Chủ hồ sơ, trạng thái hồ sơ, hợp đồng đã ký, số tiền được duyệt |
| Ra quyết định nghiệp vụ | Không | Có |
| Gửi lại request khi lỗi | Không bao giờ | Không áp dụng: Saga là nơi nhận |

Số tiền giải ngân luôn lấy từ số được duyệt mà Saga đã lưu. Số tiền trong request chỉ dùng để đối chiếu, lệch thì từ chối và ghi audit.

**Đã cân nhắc.**
- *BFF kiểm tra quyền sở hữu và trạng thái để chặn sớm.* Tiết kiệm được một lời gọi, nhưng tạo ra hai nơi quyết định. BFF cũng không có dữ liệu để kiểm tra, trừ khi giữ bản sao.
- *BFF tự gửi lại khi kết nối tới Saga bị đứt.* Saga có thể đã commit trước khi kết nối đứt. Việc gửi lại thuộc về client, dùng cùng idempotency key (xem [quyết định 11](#11-chống-gửi-trùng-tại-saga-trong-cùng-transaction-với-dữ-liệu-nghiệp-vụ)).

**Đánh đổi.** Mọi request sai quyền hay sai trạng thái vẫn đi tới Saga rồi mới bị chặn. BFF không tự trả lời được trạng thái hồ sơ khi Saga ngừng hoạt động.

**Bằng chứng.** [Bảo mật và audit](highlights/security-audit.md) · [Demo 04: ký hợp đồng và bảo mật](demo/04-contract-signing-security.md) · Luật ArchUnit "BFF không truy cập database" trong [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md)

### 2. BFF là ứng dụng Spring MVC chạy virtual thread

**Bối cảnh.** BFF phải gộp dữ liệu dashboard từ CRM và Core, chuyển file chứng từ sang kho chứng từ, và chuyển lệnh sang Saga. Phần lớn thời gian của BFF là chờ lời gọi mạng. Tên dự án có chữ "API Gateway", nhưng BFF làm nhiều hơn việc định tuyến: nó kiểm tra request, gộp dữ liệu và quyết định khi nào dùng giá trị thay thế.

**Quyết định.** Cả ba ứng dụng dùng Spring Boot 3.5 với Spring MVC (mô hình mỗi request một luồng xử lý, code viết tuần tự) trên Java 21, và bật virtual thread (luồng nhẹ do JVM quản lý, chờ I/O mà không chiếm luồng hệ điều hành). BFF là một ứng dụng Spring Boot bình thường có logic riêng, không phải một sản phẩm gateway cấu hình bằng route.

**Đã cân nhắc.**
- *Spring WebFlux (lập trình reactive).* Chịu tải tốt khi chờ I/O, nhưng code khó đọc, stack trace khó lần, và mọi thư viện phải là non-blocking. Virtual thread cho cùng lợi ích chờ I/O mà code vẫn tuần tự. WebFlux bị một luật ArchUnit cấm.
- *Spring Cloud Gateway, Kong.* Hợp với việc định tuyến và chính sách chung (rate limit, CORS). Không hợp với việc gộp dữ liệu, kiểm tra hợp đồng chặt và xử lý suy giảm theo từng phần.

**Đánh đổi.** Không có sẵn các tính năng của một sản phẩm gateway như rate limit, quản lý route hay API key. Dashboard gọi CRM và Core lần lượt, nên thời gian phản hồi xấu nhất bằng tổng hai lần chờ.

**Bằng chứng.** `spring.threads.virtual.enabled: true` trong `application.yaml` của cả ba ứng dụng · [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md) (nhóm "Chống mẫu xấu")

### 3. Mỗi ứng dụng giữ mô hình riêng, chỉ chia sẻ hợp đồng qua mạng

**Bối cảnh.** BFF, Saga và Simulator nằm chung một repo. Các lớp request và response giữa chúng trông giống nhau, nên rất dễ muốn gom vào một thư viện dùng chung.

**Quyết định.**
- Repo không có `pom.xml` cha. Mỗi ứng dụng có `./mvnw` riêng, database riêng, và không ứng dụng nào import code của ứng dụng khác. Một luật ArchUnit chặn import chéo.
- Thứ hai bên phải giữ tương thích là **hợp đồng qua mạng**. Adapter ở mỗi phía chuyển hợp đồng đó sang kiểu nghiệp vụ của ứng dụng mình.
- **Giao thức đi theo hệ thống bên kia.** BFF gọi Saga bằng REST. Saga gọi dịch vụ phí và Rule engine bằng gRPC, gọi AML, CIC, eKYC và Core bằng REST. Ngân hàng thật cũng vậy: bên gọi không chọn được giao thức của hệ thống lõi, nên Saga phải làm việc được với cả hai. Với gRPC, file `.proto` là một hợp đồng có kiểu, và kết quả nghiệp vụ là enum có giá trị `UNSPECIFIED`, nên bên gọi buộc phải xử lý trường hợp không nhận ra. Kiểu sinh từ `.proto` chỉ được nằm trong adapter tương ứng.

**Đã cân nhắc.**
- *Thư viện Java dùng chung chứa DTO và client.* Giảm code lặp, nhưng đổi thư viện thì cả bên gọi lẫn bên nhận phải nâng phiên bản và triển khai cùng lúc.
- *Maven multi-module có `pom.xml` cha.* Build tiện hơn, nhưng làm mờ ranh giới giữa ba ứng dụng vốn được triển khai độc lập.

**Đánh đổi.** Phần ánh xạ dữ liệu bị viết lặp ở mỗi phía. File `.proto` được chép ở cả Saga lẫn Simulator. Chưa có contract test tự động giữa hai bên: mỗi bên tự kiểm phía mình bằng MockWebServer hoặc gRPC in-process.

**Bằng chứng.** [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md) (nhóm "Ứng dụng" và "Kiểu sinh từ `.proto`") · [Sơ đồ tích hợp](architecture.md#tổng-quan)

### 4. Mỗi chặng gọi dùng token dịch vụ riêng, token của khách dừng ở BFF

**Bối cảnh.** Saga cần biết khách nào đang thao tác để kiểm tra chủ hồ sơ. Cách dễ nhất là chuyển tiếp token của khách từ BFF sang Saga, rồi từ Saga sang hệ thống ngoài.

**Quyết định.**
- Danh tính khách chỉ lấy từ JWT do Keycloak cấp và đã được BFF kiểm tra, không bao giờ lấy từ body hay tham số request.
- BFF gọi Saga bằng **token dịch vụ của chính BFF** (client credentials), kèm danh tính khách trong header `X-Customer-Subject` và `X-Customer-Cif-Code`. Saga chỉ tin các header này khi token có `azp` (client đã xin token) đúng là BFF.
- Saga gọi Simulator bằng token dịch vụ của Saga. Mỗi endpoint của Simulator đòi đúng một scope, và Keycloak chỉ cấp cho mỗi client đúng các scope của nó.

**Đã cân nhắc.**
- *Chuyển tiếp token của khách qua mọi chặng.* Saga không phân biệt được request đến từ BFF hay từ người đang cầm một token bị lộ, và token đó dùng được ở mọi nơi chấp nhận nó.
- *Tự ký JWT trong ứng dụng thay cho Keycloak.* Ít hạ tầng hơn, nhưng phải tự viết phần cấp, xoay khóa và thu hồi token, không giống cách ngân hàng làm.

**Đánh đổi.** Thêm một lần xin token dịch vụ cho mỗi chặng (được lưu tạm tới gần lúc hết hạn). Môi trường local cần chạy Keycloak. Các ứng dụng vẫn gọi nhau bằng HTTP thường, chưa có mTLS.

**Bằng chứng.** [Bảo mật và audit](highlights/security-audit.md) · [Sơ đồ xác thực](architecture.md#xác-thực-giữa-các-thành-phần) · [Demo 04](demo/04-contract-signing-security.md)

---

## Tiền và kết quả chưa rõ

### 5. Điều phối giải ngân bằng một bảng trạng thái

**Bối cảnh.** Giải ngân gồm các bước ở hai hệ thống không chung database: thu phí ở dịch vụ phí, chuyển tiền ở Core, và hoàn phí nếu Core từ chối. Không thể gói các bước này vào một transaction, và tiến trình có thể dừng ở bất kỳ bước nào.

**Quyết định.** Dùng Saga kiểu **orchestration** (một nơi điều phối quyết định bước tiếp theo). Mỗi giao dịch giải ngân là một dòng trong `disbursement_transaction`. Cột `execution_status` vừa là trạng thái vừa là nhật ký của Saga. Worker đọc trạng thái, làm đúng một bước, ghi kết quả xuống database, rồi bước sau mới chạy. Luồng được viết riêng cho giải ngân, không qua một framework Saga hay workflow engine.

**Đã cân nhắc.**
- *Distributed transaction (2PC, XA).* Hệ thống ngân hàng bên ngoài thường không hỗ trợ. Nếu có, mọi bên phải giữ khóa suốt lời gọi chậm nhất.
- *Choreography (mỗi service phát sự kiện, service khác tự phản ứng).* Cần message broker, và luồng giải ngân bị rải ra nhiều nơi. Muốn biết một giao dịch đang ở đâu phải ghép sự kiện từ nhiều service.
- *Workflow engine (Temporal, Camunda) hoặc Spring Statemachine.* Thêm một hệ thống phải vận hành, và trạng thái nằm ngoài database của ứng dụng. Với ba bước, bảng trạng thái cộng `UPDATE` có điều kiện là đủ và kiểm chứng được bằng integration test. Cả ba bị luật ArchUnit cấm.

**Đánh đổi.** Logic điều phối là code tự viết. Muốn thêm bước hay thêm luồng thì phải tự viết thêm trạng thái, ràng buộc và test, không có công cụ hiển thị workflow sẵn.

**Bằng chứng.** [Saga bù trừ](highlights/saga-compensation.md) · [Vòng đời giao dịch giải ngân](architecture.md#giao-dịch-giải-ngân-disbursement_transaction)

### 6. Không gọi hệ thống ngoài khi đang mở transaction

**Bối cảnh.** Lời gọi tới dịch vụ phí hay Core có thể mất vài giây. Nếu lời gọi nằm trong transaction, kết nối database và khóa dòng bị giữ suốt thời gian đó. Tệ hơn, rollback không hủy được một khoản tiền mà hệ thống ngoài đã ghi.

**Quyết định.** Mọi lời gọi ra ngoài nằm **giữa** hai transaction ngắn. Transaction trước nhận việc hoặc lưu mã thao tác. Transaction sau ghi kết quả bằng câu `UPDATE` có điều kiện. API xác nhận giải ngân chỉ ghi lệnh và trả `202 Accepted`, không gọi hệ thống ngoài nào.

**Đã cân nhắc.**
- *Bọc cả bước trong `@Transactional`.* Đơn giản nhất, nhưng gây ra đúng hai vấn đề ở trên.
- *Gọi hệ thống ngoài ngay trong API xác nhận rồi trả kết quả đồng bộ.* Khách phải chờ toàn bộ chuỗi, và request đứt giữa chừng thì không ai làm tiếp.

**Đánh đổi.** Luôn có khoảng hở giữa "hệ thống ngoài đã xử lý" và "Saga đã lưu kết quả". Các quyết định 7, 8 và 11 tồn tại để xử lý khoảng hở này. Khách phải hỏi lại trạng thái thay vì nhận kết quả ngay.

**Bằng chứng.** Luật ArchUnit `disbursement_orchestration_must_not_be_transactional`, cùng bước tự kiểm tra lúc chạy trong `DisbursementOrchestrationService` ([Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md))

### 7. Lệnh chuyển tiền được gửi tối đa một lần

**Bối cảnh.** Saga gửi lệnh chuyển tiền rồi hết thời gian chờ. Có thể lệnh chưa tới Core. Cũng có thể Core đã chuyển tiền xong, chỉ là câu trả lời bị mất. Saga không phân biệt được hai trường hợp này.

**Quyết định.**
- Saga sinh `core_trace_no`, ghi mã này cùng trạng thái `CORE_DISBURSING` và commit, **rồi** mới gửi lệnh.
- Từ đó về sau chỉ được **hỏi trạng thái** theo `core_trace_no` đã lưu. Không có đường nào trong code gửi lại lệnh chuyển tiền cho một giao dịch đã có mã.
- Chỉ phản hồi hợp lệ cho đúng lệnh đã gửi mới là kết quả rõ ràng. Timeout, lỗi 4xx hay 5xx, phản hồi sai định dạng, hay 404 khi hỏi trạng thái đều là "chưa rõ".

**Đã cân nhắc.**
- *Tự động retry bằng HTTP client (Spring Retry, Resilience4j).* Retry không biết lệnh trước đã có hiệu lực hay chưa.
- *Gửi lại và dựa vào việc Core tự chặn trùng.* Simulator có chặn trùng theo mã, nhưng đó chỉ là lớp phòng thủ thứ hai. Thiết kế không đặt cược vào hành vi của Core.
- *Hỏi quá N lần thì coi là thất bại.* Hết số lần hỏi không biến "chưa rõ" thành "thất bại".

**Đánh đổi.** Nếu worker chết sau khi lưu mã mà lệnh chưa kịp rời Saga, Core sẽ mãi không biết lệnh đó. Giao dịch kẹt lại và cần người đối soát (xem quyết định 9). Thiết kế chấp nhận "có thể kẹt" để không bao giờ "chuyển hai lần".

**Bằng chứng.** [Không đoán khi không biết](highlights/unknown-outcome.md) · [Demo 06: Core trả lời quá chậm](demo/06-core-unknown-outcome-recovery.md). Nhật ký Simulator ghi đúng một lệnh chuyển tiền và một lần hỏi trạng thái. · [`DisbursementWorkerRecoveryIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/adapter/in/worker/DisbursementWorkerRecoveryIT.java)

### 8. Thu phí trước, chỉ hoàn phí khi Core từ chối dứt khoát

**Bối cảnh.** Giải ngân phải thu phí và chuyển tiền. Thứ tự hai bước quyết định trường hợp xấu nhất mà hệ thống phải xử lý.

**Quyết định.**
- **Thu phí trước, chuyển tiền sau.** Dịch vụ phí từ chối thì giao dịch thất bại ngay, chưa có gì phải bù.
- **Chỉ hoàn phí khi Core từ chối dứt khoát.** Khi chưa rõ Core đã chuyển tiền chưa, Saga không hoàn phí, vì tiền có thể đã đi.
- **Quyết định hoàn phí được lưu trước khi thực hiện.** Câu `UPDATE` ghi nhận Core từ chối cũng ghi luôn `FEE_REFUNDING` và một `refund_operation_id` cố định. Mọi lần thử hoàn phí sau đó, kể cả do worker khác làm, đều dùng đúng mã này.
- **Khách chỉ thấy thất bại sau khi phí đã được trả.** Giao dịch `FAILED` và hồ sơ `DISBURSEMENT_FAILED` được ghi trong cùng một transaction, sau khi dịch vụ phí xác nhận đã hoàn.

**Đã cân nhắc.**
- *Chuyển tiền trước, thu phí sau.* Nếu thu phí thất bại, ngân hàng đã giải ngân mà còn một khoản phí phải đi truy thu, một việc khó tự động hóa hơn nhiều so với hoàn phí.
- *Trừ phí vào khoản giải ngân trong một lệnh Core.* Gọn nhất về nghiệp vụ, nhưng phụ thuộc vào việc Core hỗ trợ, và mất đi bài toán bù trừ giữa hai hệ thống mà dự án muốn giải.
- *Gọi hoàn phí ngay trong khối `catch`.* Quyết định chỉ nằm trong bộ nhớ. Worker chết ngay sau đó thì khoản phí bị bỏ quên.

**Đánh đổi.** Khách có thể thấy `DISBURSING` thêm một thời gian dù Core đã từ chối. Đó là khoảng hệ thống còn đang trả lại tiền phí. Chỉ có một thao tác bù trừ, viết riêng cho luồng này.

**Bằng chứng.** [Saga bù trừ](highlights/saga-compensation.md) · [Demo 07: Core từ chối và hoàn phí](demo/07-core-rejection-fee-refund.md) · [Demo 05: giải ngân](demo/05-disbursement.md) (dịch vụ phí từ chối)

### 9. Không tự kết luận được thì giao cho người

**Bối cảnh.** Có những trường hợp mà hỏi lại bao nhiêu lần cũng không ra kết quả: Core không bao giờ thấy lệnh, dịch vụ phí không xác nhận đã hoàn, hay một bước thẩm định không trả lời. Hỏi lại mãi thì giao dịch treo im lặng. Tự kết luận thì có thể sai về tiền hoặc về quyết định cho vay.

**Quyết định.**

| Tình huống | Hệ thống làm gì | Không làm gì |
|---|---|---|
| AML, CIC, eKYC hoặc Rule engine trả lời chưa rõ (timeout, 5xx, sai định dạng) | Hồ sơ chuyển `MANUAL_REVIEW`, dừng các bước sau | Không tự duyệt, không tự từ chối |
| Lỗi phía mình khi thẩm định (thiếu token, sai cấu hình) | Ghi `OPERATIONAL_FAILED`, hồ sơ giữ `PENDING_EVALUATION` | Không từ chối khách vì lỗi của hệ thống |
| Core vẫn chưa rõ khi quá hạn tự xử lý | Gắn cờ `CORE_OUTCOME_UNRESOLVED`, log ERROR kèm các mã cần tra | Không gửi lại lệnh, không hoàn phí, không ghi thất bại |
| Hoàn phí vẫn chưa được xác nhận khi quá hạn | Gắn cờ `FEE_REFUND_UNCONFIRMED` | Không ghi thất bại khi phí chưa được trả |
| Dịch vụ phí từ chối chính yêu cầu hoàn phí | Gắn cờ `FEE_REFUND_REQUEST_REJECTED` ngay | Không thử lại vô ích |

Khi bị gắn cờ, giao dịch giữ nguyên trạng thái để vẫn thấy được nó dừng ở bước nào, và worker không nhận giao dịch đó nữa. Cờ là một cột riêng (`operator_review_reason`), không phải một trạng thái mới. Hạn tự xử lý (`operator-review-after`, 30 phút ở profile `local`) được kiểm tra lúc khởi động là phải dài hơn lease và chu kỳ hỏi lại, để mỗi giao dịch luôn còn ít nhất một lần thử tự động.

**Đã cân nhắc.**
- *Thêm một trạng thái "chờ vận hành".* Phải sửa mọi ràng buộc đang liệt kê trạng thái, và mất thông tin giao dịch dừng ở bước nào.
- *Hỏi lại mãi không giới hạn.* Không ai biết có giao dịch đang treo.

**Đánh đổi.** Chưa có API hay màn hình cho người vận hành ghi kết luận sau khi đối soát, cũng chưa có cảnh báo chủ động. Hiện phải xử lý trực tiếp trong database. `MANUAL_REVIEW` của hồ sơ vay cũng chưa có bước duyệt tay tiếp theo.

**Bằng chứng.** [Không đoán khi không biết](highlights/unknown-outcome.md) · [Demo 03: kết quả thẩm định](demo/03-underwriting-outcomes.md) · [`DisbursementOperatorReviewIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementOperatorReviewIT.java)

### 10. Dữ liệu chỉ để đọc thì suy giảm từng phần

**Bối cảnh.** Dashboard cần tên khách từ CRM và số dư từ Core. Hai hệ thống này có thể chậm hoặc lỗi độc lập với nhau.

**Quyết định.**
- Bên nào lỗi thì chỉ phần đó dùng giá trị thay thế, phần còn lại vẫn hiển thị. API vẫn trả `200` và đánh dấu rõ phần thay thế (`FALLBACK`, `UNAVAILABLE`).
- **Số dư không lấy được là `null`, không bao giờ là `0`.** `0` là một giá trị có nghĩa: tài khoản hết tiền.
- **Lỗi lấy token dịch vụ của BFF không được thay thế.** Đó là lỗi cấu hình phía BFF, không phải lỗi của CRM hay Core. Nếu bị che bằng giá trị thay thế, mọi khách sẽ âm thầm thấy dữ liệu thay thế mà không ai phát hiện.
- Lệnh ghi không có cơ chế này: chúng hoặc thành công, hoặc trả lỗi rõ ràng.

**Đã cân nhắc.**
- *Một bên lỗi thì trả lỗi cả dashboard.* Một CRM chậm làm hỏng màn hình dù số dư vẫn lấy được.
- *Circuit breaker (tự ngừng gọi hệ thống đang hỏng trong một thời gian).* Giảm tải cho hệ thống đang hỏng, nhưng thêm trạng thái phải cấu hình và kiểm thử. Ở quy mô hiện tại, timeout 2 giây cho mỗi lời gọi là đủ.

**Đánh đổi.** Khi một hệ thống ngoài hỏng kéo dài, mỗi lần mở dashboard vẫn gọi nó một lần và chờ hết timeout.

**Bằng chứng.** [Kiểm thử bằng lỗi có chủ đích](highlights/fault-injection.md) · [Demo 01: dashboard khi hệ thống ngoài lỗi](demo/01-dashboard-degradation.md)

---

## Dữ liệu và xử lý nền

### 11. Chống gửi trùng tại Saga, trong cùng transaction với dữ liệu nghiệp vụ

**Bối cảnh.** Saga đã nhận lệnh xác nhận giải ngân nhưng khách mất kết nối trước khi nhận `202 Accepted`. Khi khách gửi lại, hồ sơ đã ở `DISBURSING`. Nếu chỉ dựa vào trạng thái hiện tại, hệ thống sẽ từ chối chính lệnh nó vừa chấp nhận.

**Quyết định.**
- Client gửi `X-Idempotency-Key` cho các lệnh tạo dữ liệu (nộp hồ sơ, xác nhận giải ngân). BFF chặn request thiếu key hoặc sai định dạng rồi chuyển key sang Saga.
- Saga lưu key, hash của nội dung và kết quả **trong cùng transaction** với việc tạo hồ sơ hoặc giao dịch. Gửi lại cùng nội dung thì nhận lại đúng kết quả cũ. Dùng lại key nhưng đổi nội dung thì nhận `409`.
- Key được kiểm tra **trước** trạng thái hồ sơ, nên lệnh gửi lại hợp lệ không bị từ chối vì hồ sơ đã đổi trạng thái.
- Mỗi chặng gọi ra ngoài cũng có mã riêng do bên gửi tạo một lần: `fee_operation_id`, `refund_operation_id`, `core_trace_no`.

Ba loại mã trả lời ba câu hỏi khác nhau. `X-Idempotency-Key` trả lời "khách có đang gửi lại lệnh cũ không". `X-Correlation-ID` dùng để lần theo một request qua cả ba ứng dụng. `core_trace_no` dùng để hỏi Core về đúng giao dịch đã gửi.

**Đã cân nhắc.**
- *Chống trùng ở BFF hoặc bằng Redis.* Bản ghi chống trùng chỉ đúng khi được commit cùng với thay đổi nghiệp vụ. Chỉ Saga có transaction đó. Đặt ở nơi khác là tạo thêm một nguồn dữ liệu có thể lệch với database.
- *Kiểm tra "đã có hồ sơ giống vậy chưa" rồi mới tạo.* Hai request đồng thời cùng thấy "chưa có".

**Đánh đổi.** Client phải tự sinh và giữ key. Bản ghi chống trùng chưa có hạn dùng và chưa có job dọn dẹp. Ký hợp đồng nhận ra request gửi lại bằng `contractVersion` đã ký thay vì key.

**Bằng chứng.** [Idempotency](highlights/idempotency.md) · [Demo 02: gửi lại request nộp hồ sơ](demo/02-idempotent-submit.md) · [`ConfirmDisbursementIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementIT.java)

### 12. Worker nhận việc thẳng từ PostgreSQL

**Bối cảnh.** Lúc nhận lệnh, Saga tạo bản ghi giao dịch và chuyển hồ sơ sang `DISBURSING` trong cùng một transaction. Phải có cách để worker biết có việc mới, và để hai worker không làm cùng một việc.

**Quyết định.**
- **Chính bản ghi đã commit là việc cần làm.** Worker quét bảng theo chu kỳ, không cần phát thêm thông báo qua hàng đợi.
- Worker nhận việc bằng `FOR UPDATE SKIP LOCKED` (bỏ qua dòng worker khác đang khóa, không đứng chờ) rồi giữ việc bằng **lease** (quyền xử lý có thời hạn, 15 giây ở profile `local`). Worker chết thì worker khác nhận lại khi lease hết hạn.
- Mọi lần ghi kết quả là một câu `UPDATE` có điều kiện về `version`, trạng thái và người đang giữ lease. Worker cũ mất lease sẽ ghi được 0 dòng.
- Lúc khởi động, ứng dụng kiểm tra lease dài hơn lời gọi chậm nhất cộng khoảng an toàn. Cấu hình sai thì không khởi động.

**Đã cân nhắc.**
- *Gửi thông báo qua Kafka hoặc RabbitMQ.* Phải xử lý trường hợp database đã commit mà thông báo chưa tới nơi. Muốn đúng thì cần thêm *transactional outbox* (lưu sự kiện cùng transaction với dữ liệu nghiệp vụ, rồi chuyển đi sau). Ở đây không có hệ thống nào khác cần nhận sự kiện, nên bảng giao dịch đã đóng luôn vai trò outbox.
- *Khóa phân tán bằng Redis, hoặc `synchronized` trong Java.* Redis là thêm hạ tầng. `synchronized` chỉ có tác dụng trong một instance.
- *`SELECT ... FOR UPDATE` không có `SKIP LOCKED`.* Các worker xếp hàng chờ cùng một dòng.

**Đánh đổi.** Database nhận truy vấn quét cả lúc rảnh. Việc mới chờ tối đa một chu kỳ quét (500ms ở profile `local`). Lease dựa vào đồng hồ của ứng dụng, nên các instance cần đồng bộ giờ. Chưa có load test với nhiều instance.

**Bằng chứng.** [Xử lý tranh chấp](highlights/concurrency-control.md) · [`DisbursementTransactionClaimConcurrencyIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/platform/persistence/disbursement/DisbursementTransactionClaimConcurrencyIT.java)

### 13. Luật dữ liệu được giữ ở cả Java lẫn database

**Bối cảnh.** Một trạng thái sai có thể được ghi xuống từ nhiều đường: một nhánh code lỗi, một câu SQL chạy tay, hay một migration mới. Với dữ liệu tiền, một dòng sai là một sự cố.

**Quyết định.** Mỗi luật được giữ ở ba lớp, mỗi lớp bắt một loại sai:

| Lớp | Bắt được gì |
|---|---|
| Constructor của đối tượng domain | Code tạo đối tượng sai. Lỗi lộ ra ngay ở unit test. |
| Câu `UPDATE` có điều kiện | Chuyển trạng thái sai thứ tự, ghi đè dữ liệu đã cũ |
| Ràng buộc `CHECK`, `UNIQUE` của PostgreSQL | Mọi đường ghi khác, kể cả SQL chạy tay. Hơn 60 `CHECK` ở Saga, phần lớn ở dạng "có khi và chỉ khi". |

Mỗi dữ kiện chỉ lưu ở một chỗ: bảng giao dịch giải ngân không có cột số tiền, số tiền chỉ nằm ở hồ sơ vay.

**Đã cân nhắc.**
- *Chỉ kiểm tra trong Java.* Mọi đường ghi không đi qua code đều bỏ qua luật.
- *Chỉ dựa vào database.* Lỗi chỉ lộ ra lúc ghi, kèm thông báo khó hiểu.
- *Trigger kiểm tra cả bước chuyển trạng thái.* Logic bị giấu trong database, khó đọc và khó test.

**Đánh đổi.** Luật được viết ở hai nơi và phải sửa cùng nhau. Thông số sản phẩm (hạn mức, kỳ hạn) nằm trong `CHECK`, đổi sản phẩm phải viết migration.

**Bằng chứng.** [Dữ liệu tự bảo vệ](highlights/data-invariants.md)

### 14. Audit phải ghi được thì mới trả lỗi

**Bối cảnh.** Khi khách thao tác trên hồ sơ của người khác hay sửa số tiền, hệ thống phải từ chối và để lại dấu vết. Nếu ghi audit trong transaction nghiệp vụ, rollback sẽ xóa audit đúng lúc cần nó nhất.

**Quyết định.**
- Khách đọc hồ sơ của người khác nhận cùng lỗi `404 RESOURCE_NOT_FOUND` như khi hồ sơ không tồn tại, để không dò được ID nào là thật. Bên trong, Saga vẫn phân biệt và ghi `RESOURCE_OWNERSHIP_VIOLATION`.
- Sự kiện audit được ghi trong một **transaction ngắn riêng**, ngoài transaction nghiệp vụ, và commit **trước** khi trả lỗi.
- Không ghi được audit thì trả `500`, không trả lỗi nghiệp vụ (fail-closed: khi không chắc thì chọn hướng an toàn).
- Port lưu audit chỉ có thao tác thêm. Bảng không lưu token, OTP, CIF hay body của request.

**Đã cân nhắc.**
- *Trả `403` khi không phải chủ hồ sơ.* `403` cho biết hồ sơ có tồn tại.
- *Ghi audit kiểu "được thì tốt", lỗi thì bỏ qua.* Thiếu dấu vết chỉ được phát hiện khi đi điều tra.

**Đánh đổi.** Khả năng trả lỗi nghiệp vụ phụ thuộc vào việc lưu được bằng chứng: database audit lỗi thì khách nhận `500`. "Chỉ thêm" mới được đảm bảo ở mức code, user database vẫn có quyền `UPDATE` và `DELETE`.

**Bằng chứng.** [Bảo mật và audit](highlights/security-audit.md) · [Demo 04](demo/04-contract-signing-security.md)

---

## Kiểm chứng

### 15. Integration test chạy trên PostgreSQL thật

**Bối cảnh.** Các luật quan trọng nhất của dự án, như "một giao dịch cho mỗi hồ sơ" hay "hai worker không làm cùng một việc", là luật về transaction và tranh chấp. Mock repository hay database trong bộ nhớ không chứng minh được chúng.

**Quyết định.** Integration test dùng Testcontainers để chạy PostgreSQL thật, với đúng các migration Flyway mà ứng dụng dùng. Test kiểm tra được khóa dòng, `SKIP LOCKED`, ràng buộc `UNIQUE` và `CHECK`, và kết quả sau rollback. Hibernate chạy ở chế độ `validate`, nên entity lệch schema thì ứng dụng không khởi động.

**Đã cân nhắc.** *H2 hoặc database trong bộ nhớ.* Nhanh hơn, nhưng khác PostgreSQL ở đúng những chỗ cần kiểm tra: khóa dòng, `SKIP LOCKED`, cách `CHECK` xử lý `NULL`.

**Đánh đổi.** Test cần Docker và chạy chậm hơn unit test.

**Bằng chứng.** [`ConfirmDisbursementConcurrencyIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementConcurrencyIT.java) · [`ConfirmDisbursementRollbackIT`](../lending-saga-orchestrator/src/test/java/com/digitalbank/lending/saga/disbursement/application/service/ConfirmDisbursementRollbackIT.java)

### 16. Một Simulator có trạng thái đóng vai mọi hệ thống ngoài

**Bối cảnh.** Có những câu hỏi chỉ phía nhận lệnh mới trả lời được: Core đã nhận bao nhiêu lệnh chuyển tiền với mã này? Sau khi AML từ chối, CIC có bị gọi không? Ngoài ra, lỗi giả lập phải giống lỗi thật ở chi tiết quan trọng, ví dụ Core đã chuyển tiền nhưng câu trả lời không về.

**Quyết định.** Một ứng dụng Spring Boot riêng, có database riêng, đóng vai 8 hệ thống: CRM, Core Banking, kho chứng từ, AML, CIC, eKYC, Rule engine và dịch vụ phí. Simulator:
- lưu giao dịch theo mã do bên gọi gửi, nên nhiều lời gọi liên tiếp cùng tác động lên một giao dịch, và gửi lại thì nhận lại kết quả cũ;
- ghi mọi lời gọi nhận được vào một journal riêng, làm nguồn đối chứng độc lập với dữ liệu Saga tự ghi;
- bật được 9 loại lỗi bằng một lệnh. Ví dụ `CORE_UNKNOWN_OUTCOME` commit giao dịch **rồi** mới trả lời chậm hơn timeout của Saga.

Simulator bị luật ArchUnit cấm chứa khái niệm nghiệp vụ cho vay, để nó chỉ đóng vai hệ thống bên ngoài.

**Đã cân nhắc.**
- *WireMock.* Tốt cho phản hồi cố định, nhưng vẫn phải tự mô hình hóa việc lưu giao dịch, tra cứu lại theo mã và đếm số lần gọi. WireMock chủ yếu dành cho HTTP, còn gRPC phải cần thêm extension.
- *Mỗi hệ thống ngoài một ứng dụng giả lập riêng.* Gần thực tế hơn, nhưng tám ứng dụng là quá nhiều để chạy và bảo trì trên một máy.

**Đánh đổi.** Phải duy trì thêm một ứng dụng và một schema database. Mỗi lúc chỉ bật được một loại lỗi, áp cho mọi request. Hành vi chặn trùng và tra trạng thái là của bản giả lập (xem [các giả định](#giả-định-cần-xác-nhận-khi-tích-hợp-hệ-thống-thật)).

**Bằng chứng.** [Kiểm thử bằng lỗi có chủ đích](highlights/fault-injection.md) · [README của Simulator](../external-systems-simulator/README.md) · [Demo 06](demo/06-core-unknown-outcome-recovery.md)

### 17. Ranh giới kiến trúc được viết thành test

**Bối cảnh.** Các quyết định trên chỉ có giá trị khi code tiếp tục tuân theo chúng. Ranh giới thường bị phá dần qua từng commit: một controller gọi thẳng repository, một `@Transactional` bao quanh lời gọi Core.

**Quyết định.** Mỗi ứng dụng chia theo kiến trúc hexagonal (nghiệp vụ ở giữa, web, database và client gọi ra ngoài là adapter). Hơn 90 luật ArchUnit chạy cùng unit test ở mỗi lần build. Ngoài các luật về tầng và module, có một nhóm luật giữ trực tiếp các quyết định ở tài liệu này: không mở transaction quanh lời gọi ra ngoài, không tự động retry thao tác trên hồ sơ, port audit chỉ có thao tác thêm, không có trường OTP trong lệnh ghi. Các service quan trọng còn tự kiểm tra lúc chạy rằng chúng không nằm trong một transaction.

**Đã cân nhắc.**
- *Sơ đồ kiến trúc cộng code review.* Sơ đồ không tự kiểm tra được.
- *Mỗi tầng một module Maven.* Ép được hướng phụ thuộc, nhưng không diễn đạt được luật về annotation, tên class hay trường của một class cụ thể.

**Đánh đổi.** Một số luật dựa vào tên class hoặc package: đổi tên mà quên sửa luật thì mất bảo vệ mà không ai được báo.

**Bằng chứng.** [Kiến trúc được kiểm tra tự động](highlights/architecture-rules.md)

---

## Những thứ cố ý không làm

Các công nghệ dưới đây thường xuất hiện trong hệ thống ngân hàng. Dự án cố ý không dùng vì hai lý do:

- **Lý do kỹ thuật:** ở phạm vi hiện tại, chúng không bảo vệ thêm luật nghiệp vụ nào. Cột thứ hai giải thích lý do này cho từng mục.
- **Lý do nguồn lực:** đây là dự án cá nhân, có quỹ thời gian và nguồn lực mà tác giả đã xác định từ đầu. Các mục có điều kiện ở cột "Khi nào nên thêm" vượt quá quỹ đó. Tác giả chọn dồn công sức vào việc làm đúng và kiểm chứng kỹ luồng tiền, thay vì thêm hạ tầng chưa có luật nghiệp vụ nào cần đến.

Các mục ghi "Không có kế hoạch" thì bị loại vì lý do kỹ thuật, dù có thêm thời gian cũng không chọn.

| Không dùng | Vì sao hiện tại không cần | Khi nào nên thêm |
|---|---|---|
| Kafka, RabbitMQ | Không có hệ thống nào khác cần nhận sự kiện. Worker đọc thẳng bản ghi đã commit ([quyết định 12](#12-worker-nhận-việc-thẳng-từ-postgresql)). | Khi có hệ thống khác phải phản ứng với việc giải ngân, ví dụ gửi thông báo hay cập nhật kế toán. |
| Transactional outbox | Bảng `disbursement_transaction` đã đóng vai trò này cho chính Saga. | Cùng lúc với message broker. |
| Redis (cache, khóa phân tán, idempotency) | PostgreSQL là nguồn dữ liệu duy nhất. `SKIP LOCKED` và `UNIQUE` đã giải quyết khóa và chống trùng. | Khi dashboard cần cache vì tải đọc lớn. |
| Temporal, Camunda, Spring Statemachine | Luồng có ba bước. Bảng trạng thái và `UPDATE` có điều kiện là đủ ([quyết định 5](#5-điều-phối-giải-ngân-bằng-một-bảng-trạng-thái)). | Khi có nhiều luồng dài, nhiều bước chờ người, cần hiển thị workflow. |
| 2PC, XA | Hệ thống ngoài không hỗ trợ, và không thể giữ khóa qua lời gọi mạng. | Không có kế hoạch. |
| Choreography bằng sự kiện | Khó biết một giao dịch đang ở đâu. | Không có kế hoạch cho luồng tiền. |
| Spring WebFlux | Virtual thread cho cùng lợi ích chờ I/O mà code vẫn tuần tự ([quyết định 2](#2-bff-là-ứng-dụng-spring-mvc-chạy-virtual-thread)). | Không có kế hoạch. |
| Spring Cloud Gateway, Kong | BFF cần gộp dữ liệu và kiểm tra hợp đồng, không chỉ định tuyến. | Khi cần rate limit, quản lý API key hay định tuyến cho nhiều BFF. Gateway khi đó đứng **trước** BFF. |
| Tự động retry (Spring Retry, Resilience4j) | Retry một lệnh ghi có thể thực hiện nó hai lần. Retry được thay bằng mã thao tác cố định và hỏi trạng thái. | Chỉ cho lời gọi đọc, khi có số liệu về lỗi tạm thời. |
| Circuit breaker | Timeout ngắn và suy giảm từng phần đủ cho quy mô hiện tại ([quyết định 10](#10-dữ-liệu-chỉ-để-đọc-thì-suy-giảm-từng-phần)). | Khi hệ thống ngoài hỏng kéo dài làm cạn tài nguyên của BFF. |
| Thư viện DTO dùng chung | Buộc các ứng dụng nâng phiên bản cùng lúc ([quyết định 3](#3-mỗi-ứng-dụng-giữ-mô-hình-riêng-chỉ-chia-sẻ-hợp-đồng-qua-mạng)). | Không có kế hoạch. Hợp đồng nên được kiểm bằng contract test. |
| H2, mock repository cho integration test | Không kiểm được khóa dòng và ràng buộc thật ([quyết định 15](#15-integration-test-chạy-trên-postgresql-thật)). | Không có kế hoạch. |
| WireMock | Không giữ trạng thái giao dịch giữa các lời gọi ([quyết định 16](#16-một-simulator-có-trạng-thái-đóng-vai-mọi-hệ-thống-ngoài)). | Khi kiểm một hệ thống thật chỉ cần phản hồi cố định. |
| Giao diện người dùng, Swagger UI | Dự án tập trung vào backend. Kết quả được trình bày bằng [demo có báo cáo](demo/00-full-journey.md) chạy với cả ba ứng dụng. | Khi cần bàn giao API cho đội frontend. |

## Giả định cần xác nhận khi tích hợp hệ thống thật

Các quyết định ở phần "Tiền và kết quả chưa rõ" dựa vào hành vi của hệ thống bên kia. Simulator cài đặt đúng các hành vi này, nhưng hệ thống thật cần được xác nhận:

| Giả định | Quyết định phụ thuộc | Nếu không đúng |
|---|---|---|
| Core có API tra trạng thái theo mã tham chiếu của bên gửi (`core_trace_no`) | 7, 9 | Phải đối soát theo file hoặc báo cáo cuối ngày. Giao dịch chưa rõ chờ lâu hơn. |
| Core chặn trùng theo mã tham chiếu của bên gửi | 7 | Lệnh cũ đến muộn có thể tạo giao dịch thứ hai. Thiết kế vẫn không gửi lại, nhưng mất lớp phòng thủ thứ hai. |
| Core trả từ chối dứt khoát, phân biệt được với lỗi kỹ thuật | 8 | Không hoàn phí tự động được. Mọi lần Core lỗi đều phải chờ người. |
| Dịch vụ phí chặn trùng theo mã thu phí và mã hoàn phí | 8, 11 | Thử lại có thể thu hoặc hoàn hai lần. Phải đổi sang hỏi trạng thái như với Core. |
| AML, CIC, eKYC trả lời trong thời gian chờ của Saga | 9 | Nhiều hồ sơ rơi vào `MANUAL_REVIEW`. Cần chỉnh timeout hoặc thêm lần thử lại cho lời gọi đọc. |

Các giới hạn khác của hệ thống hiện tại (chưa có công cụ cho người vận hành, chưa có thông báo đẩy, chỉ chạy local) được liệt kê ở [tài liệu kiến trúc](architecture.md#giới-hạn-của-kiến-trúc-hiện-tại) và ở mục "Giới hạn" cuối mỗi tài liệu highlight.
