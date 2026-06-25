# `build-all.sh`

## 1. Mục đích

`build-all.sh` dùng để build và verify toàn bộ ba application của MVP trong workspace:

```text id="bgy34a"
lending-bff-gateway
lending-saga-orchestrator
external-systems-simulator
```

Script này giúp kiểm tra nhanh rằng cả ba deployable unit vẫn build độc lập, không bị lỗi compile, test hoặc Maven configuration.

Nên chạy script này trước khi commit hoặc trước khi xác nhận một giai đoạn/công việc đã hoàn thành.

---

## 2. Vị trí file

```text id="f3lwf3"
scripts/build-all.sh
```

Chạy từ workspace root:

```bash id="1ls8o2"
./scripts/build-all.sh
```

---

## 3. Script làm gì?

Khi chạy, script thực hiện lần lượt các bước sau:

```text id="t8eq52"
1. Xác định workspace root.
2. Duyệt qua ba application trong danh sách cố định.
3. Kiểm tra thư mục application có tồn tại không.
4. Kiểm tra mỗi application có file pom.xml không.
5. Kiểm tra Maven Wrapper mvnw có tồn tại và có quyền execute không.
6. Chạy ./mvnw clean verify trong từng application.
7. Nếu application nào lỗi, script dừng ngay.
8. Nếu cả ba application đều pass, script in BUILD_ALL_OK.
```

Danh sách application được build:

```text id="vzokx0"
lending-bff-gateway
lending-saga-orchestrator
external-systems-simulator
```

---

## 4. Cú pháp sử dụng

```bash id="bw0xeb"
./scripts/build-all.sh
```

Script hiện không nhận tham số.

---

## 5. Output thành công

Khi chạy thành công, terminal sẽ có dạng:

```text id="9ltvom"
BUILD_ALL_START
ROOT_DIR=/path/to/digital-lending-mvp-workspace

============================================================
Building lending-bff-gateway
============================================================
...
BUILD_OK app=lending-bff-gateway

============================================================
Building lending-saga-orchestrator
============================================================
...
BUILD_OK app=lending-saga-orchestrator

============================================================
Building external-systems-simulator
============================================================
...
BUILD_OK app=external-systems-simulator

BUILD_ALL_OK
```

Dòng quan trọng nhất là:

```text id="x5fqq7"
BUILD_ALL_OK
```

Nếu thấy dòng này, có nghĩa là cả ba application đã build và verify thành công.

---

## 6. Điều kiện cần có trước khi chạy

Trước khi chạy script, cần bảo đảm:

```text id="6s39sm"
1. Đang đứng ở workspace root.
2. Ba thư mục application tồn tại.
3. Mỗi application có pom.xml.
4. Mỗi application có Maven Wrapper.
5. File mvnw của từng application có quyền execute.
6. Máy đã có Java version phù hợp với project.
```

