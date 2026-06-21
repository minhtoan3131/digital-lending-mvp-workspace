## PostgreSQL Local Initialization

Thư mục này dành cho PostgreSQL initialization của môi trường local.


### Dự kiến chứa về sau
```text
init script tạo database
init script tạo user
init script phân quyền
script kiểm tra quyền truy cập chéo
```


### Logical database dự kiến
```text
saga_db
simulator_db
keycloak_db
```


### User dự kiến
```text
saga_user
simulator_user
keycloak_user
```


### Ranh giới

Thư mục này chỉ dành cho database shell và quyền truy cập local.

Không đặt Flyway migration nghiệp vụ của Saga tại đây.

Không đặt Flyway migration của Simulator tại đây.

Không tạo bảng nghiệp vụ như:
```text
loan_application
disbursement_transaction
idempotency_record
outbox_event
dlq_record
security_audit_event
```


Các bảng nghiệp vụ thuộc các giai đoạn persistence/business sau.
