# Hệ thống Quản lý & Điều phối Cứu hộ Thiên tai — Backend

> **Smart Crisis Management System (KLTN 2026)** — Hệ thống Backend xây dựng theo kiến trúc **Microservices** tích hợp **GIS (PostGIS)**, **Event-Driven (Apache Kafka)**, **gRPC**, **Redis GEO** và **WebSocket (STOMP)** nhằm tập trung hóa thông tin khẩn cấp và hỗ trợ điều phối cứu hộ theo thời gian thực.

---

## 1. Tổng quan hệ thống

Hệ thống kết nối 3 nhóm người dùng chính (**Người dân**, **Đội cứu hộ**, **Điều phối viên & Quản trị viên**) thông qua nền tảng Web và Mobile:

- Tiếp nhận yêu cầu cầu cứu (SOS) đa kênh: từ ứng dụng di động (có hỗ trợ **Offline-first** và dự phòng **SMS**), cũng như trích xuất thông tin cứu hộ từ mạng xã hội thông qua **n8n + Gemini AI** để điều phối viên xác minh.
- Trực quan hóa dữ liệu không gian (GIS) cho yêu cầu SOS, điểm nguy hiểm, điểm an toàn, kho cứu trợ và vùng điều phối.
- Theo dõi vị trí đội cứu hộ theo thời gian thực (Redis GEO + Kafka + WebSocket) và đề xuất lộ trình di chuyển theo mức độ rủi ro (Goong Maps + vùng nguy hiểm).
- Quản lý chiến dịch cứu hộ, đội cứu hộ, kho vật tư và lịch sử thực hiện nhiệm vụ.

---

## 2. Công nghệ sử dụng

| Nhóm | Công nghệ |
| :--- | :--- |
| **Ngôn ngữ & Framework** | Java 21, Spring Boot 4.1.0, Spring Cloud 2025.1.2 |
| **Microservices & Routing** | Spring Cloud Gateway, Spring Cloud Config Server, Netflix Eureka |
| **Giao tiếp liên dịch vụ** | REST API, gRPC (Protobuf), Apache Kafka (KRaft mode) |
| **Thời gian thực** | WebSocket (STOMP), Redis GEO |
| **Cơ sở dữ liệu & Cache** | PostgreSQL 15 + PostGIS 3.3, Redis 7 |
| **Tích hợp bên thứ 3** | Goong Maps API, Google Gemini AI, Weather API, SMS/OTP Gateway, n8n |
| **Công cụ & Kiểm thử** | Maven Wrapper (`mvnw`), MapStruct 1.6, Lombok, Docker / Docker Compose, k6 |

---

## 3. Kiến trúc & Danh sách dịch vụ

### 3.1. Infrastructure Services (`infrastructure/`)

| Dịch vụ | Port HTTP | Vai trò |
| :--- | :---: | :--- |
| `config-service` | `8888` | Quản lý cấu hình tập trung cho toàn bộ Microservices |
| `eureka-server` | `8761` | Service Registry & Discovery |
| `api-gateway` | `8000` | Cổng vào duy nhất (Routing, xác thực JWT, Rate Limiting với Redis) |

### 3.2. Core Business Services (`core-service/`)

| Dịch vụ | Port HTTP | Port gRPC | Database | Vai trò chính |
| :--- | :---: | :---: | :--- | :--- |
| `user-service` | `8081` | `9091` | `user_db` | Xác thực (JWT, OTP, đổi/quên mật khẩu), quản lý người dùng, hồ sơ nâng cấp cứu hộ viên |
| `resource-management-service` | `8082` | `9092` | `resource_db` | Quản lý chiến dịch, đội cứu hộ, kho chiến dịch, danh mục vật tư và phân bổ nguồn lực |
| `dispatch-service` | `8083` | — | `dispatch_db` | Nghiệp vụ lõi GIS (PostGIS): điểm bản đồ, yêu cầu SOS, điểm nguy hiểm/an toàn, vùng điều phối, phân công nhiệm vụ, gợi ý lộ trình và theo dõi vị trí đội |
| `notification-service` | `8084` | — | `notification_db` | Lưu trữ thông báo, truyền phát dữ liệu thời gian thực (vị trí đội, trạng thái SOS, thông báo mới) qua WebSocket (STOMP) |
| `integration-service` | `8085` | `9095` | — | Tích hợp Goong Maps, Gemini AI (đánh giá mức độ khẩn cấp, trích xuất tin SOS), thời tiết, SMS/OTP và webhook nhận dữ liệu từ n8n |
| `common-lib` | — | — | — | Thư viện dùng chung: DTO, Protobuf/gRPC stubs, Kafka event schemas, response & exception chuẩn |
| `social-collector` | — | — | — | Hỗ trợ thu thập và chuẩn hóa nguồn tin cứu hộ từ mạng xã hội |

### 3.3. Hạ tầng hỗ trợ (`docker-compose.yaml`)

| Thành phần | Port | Ghi chú |
| :--- | :---: | :--- |
| PostgreSQL + PostGIS | `5432` | Cơ sở dữ liệu quan hệ & không gian địa lý |
| Redis 7 | `6379` | Lưu tọa độ đội cứu hộ (Redis GEO), cache, rate-limit |
| Apache Kafka (KRaft) | `9094` (host) / `29092` (internal) | Message Broker bất đồng bộ giữa các service |
| Kafka UI | `8080` | Giao diện quản trị topic/consumer Kafka |
| n8n | `5678` | Tự động hóa thu thập tin tức thiên tai & tin cầu cứu |

---

## 4. Cấu trúc dự án

```text
disaster-rescue-be-kltn2026/
├── core-service/
│   ├── common-lib/                    # Thư viện dùng chung (gRPC proto, DTO, events)
│   ├── dispatch-service/              # Điều phối cứu hộ, bản đồ GIS, lộ trình, tracking
│   ├── integration-service/           # Tích hợp Goong, Gemini AI, Weather, SMS, n8n
│   ├── notification-service/          # Thông báo & WebSocket (STOMP)
│   ├── resource-management-service/   # Chiến dịch, đội cứu hộ, kho & vật tư
│   ├── social-collector/              # Thu thập nguồn tin mạng xã hội
│   └── user-service/                  # Xác thực, phân quyền, quản lý tài khoản
├── infrastructure/
│   ├── api-gateway/                   # Spring Cloud Gateway
│   ├── config-service/                # Spring Cloud Config Server (chứa cấu hình các service)
│   └── eureka-server/                 # Eureka Service Discovery
├── deploy/                            # Cấu hình triển khai phân cụm theo nhóm EC2/Docker
│   ├── platform/                      # Reverse proxy (Caddy), Gateway, Config, Eureka
│   ├── messaging/                     # Kafka, Redis
│   ├── user-resource/                 # User & Resource Management Services
│   ├── dispatch-notification/         # Dispatch & Notification Services
│   └── integration/                   # Integration Service
├── tests/
│   └── performance/                   # Kịch bản kiểm thử hiệu năng k6 (1.000 VUs, latency)
├── docs/                              # Tài liệu kỹ thuật nội bộ
├── docker-compose.yaml                # Hạ tầng local (PostGIS, Redis, Kafka, Kafka UI, n8n)
├── Dockerfile                         # Multi-stage Dockerfile build từng service
└── pom.xml                            # Parent Maven POM (multi-module)
```

---

## 5. Biến môi trường

Tạo file `.env` ở thư mục gốc (cho `docker-compose.yaml`) với các biến chính sau:

```env
POSTGRES_USER=postgres
POSTGRES_PASSWORD=your_postgres_password
POSTGRES_PORT=5432

REDIS_PORT=6379
REDIS_PASSWORD=your_redis_password
```

Các biến cấu hình bổ sung cho từng môi trường triển khai (DB host/schema, JWT secret, Goong API Key, Gemini API Key, SMS/OTP key, `X-API-KEY` cho n8n...) được khai báo thông qua `config-service` và file môi trường tương ứng trong thư mục `deploy/`.

---

## 6. Hướng dẫn cài đặt & chạy Local

### Yêu cầu môi trường
- **JDK 21**
- **Docker & Docker Compose**
- **Maven** (hoặc dùng trực tiếp `./mvnw` / `mvnw.cmd` có sẵn)

### Bước 1: Khởi chạy hạ tầng phụ trợ
```bash
docker compose up -d
```
Tạo sẵn các database cần thiết trên PostgreSQL (nếu chưa có): `user_db`, `resource_db`, `dispatch_db`, `notification_db` (bật extension `postgis` cho `dispatch_db`).

### Bước 2: Build toàn bộ project (bao gồm `common-lib`)
```bash
# Linux / macOS
./mvnw clean install -DskipTests

# Windows
mvnw.cmd clean install -DskipTests
```

### Bước 3: Khởi chạy các dịch vụ theo thứ tự
1. `infrastructure/config-service` (port `8888`)
2. `infrastructure/eureka-server` (port `8761`)
3. `infrastructure/api-gateway` (port `8000`)
4. Các Core Services (`user-service`, `resource-management-service`, `dispatch-service`, `notification-service`, `integration-service`)

Ví dụ chạy một module bằng Maven:
```bash
./mvnw -pl infrastructure/config-service spring-boot:run
```

---

## 7. Kiểm thử hiệu năng

Các kịch bản kiểm thử tải và độ trễ thời gian thực bằng **k6** được lưu tại `tests/performance/`:
- `load-test-1000-vus.js`: Kiểm thử chịu tải lên đến 1.000 người dùng ảo đồng thời.
- `realtime-latency-test.js`: Đo độ trễ cập nhật vị trí/thông báo thời gian thực.

Xem hướng dẫn chạy chi tiết tại `tests/performance/README.md`.

---

## 8. Hệ sinh thái dự án

- **Backend (Repo này):** `disaster-rescue-be-kltn2026`
- **Web Admin & Cổng thông tin:** `disaster-rescue-fe-web-kltn2026`
- **Mobile App (Người dân & Cứu hộ viên):** `disaster-rescue-fe-mobile-kltn2026`

## 9. Nhóm thực hiện

- **Đề tài:** Khóa luận tốt nghiệp (KLTN 2026) — Khoa Công nghệ Thông tin, Trường Đại học Công nghiệp TP.HCM (IUH)
- **Sinh viên thực hiện:** Hà Thanh Tuấn, Trần Minh Trí
