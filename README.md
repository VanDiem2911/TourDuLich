# Website Tour Du Lịch - Nhóm 22 (DHKTPM19B)

Đề tài số 49: Website giới thiệu tour du lịch và cho phép đăng ký tour trực tuyến.
Tài liệu đề tài và use case nằm trong thư mục `Tài Liệu/`.

| Thành phần | Công nghệ |
|---|---|
| Backend | Java 21, Spring Boot 3.5 (Web, Data JPA, Security, Validation, Mail), JWT, BCrypt, Bucket4j, Spring AI (Gemini) |
| Cache | Redis (tùy chọn, không có Redis hệ thống vẫn chạy) |
| Frontend | React 19, Vite, React Router, Axios |
| CSDL | MariaDB 11.7 trở lên (khuyến nghị 11.8 LTS; trợ lý AI cần kiểu `VECTOR`) |
| Tài liệu API | Swagger UI / OpenAPI 3 (springdoc) |

## 1. Chạy nhanh bằng Docker (khuyến nghị)

Chỉ cần cài [Docker Desktop](https://www.docker.com/products/docker-desktop/) (có sẵn Docker Compose). Không cần cài Java, Node hay MariaDB.

```bash
git clone https://github.com/VanDiem2911/TourDuLich.git
cd TourDuLich
docker compose up --build
```

Lần đầu mất vài phút (tải image, biên dịch backend và frontend). Khi log báo backend đã khởi động, mở:

| Địa chỉ | Là gì |
|---|---|
| http://localhost:3000 | Website (khách hàng và trang quản trị `/admin`) |
| http://localhost:8080/swagger-ui.html | Tài liệu API (Swagger UI) |
| `127.0.0.1:3307`, user `root`, mật khẩu `tourdulich_root` | MariaDB, để mở bằng HeidiSQL/DBeaver |

Docker Compose tự làm các việc sau, không cần thao tác tay:
1. Dựng MariaDB 11.8 và **chạy `database/schema.sql`** để tạo database `tourdulich` cùng toàn bộ bảng.
2. Dựng Redis (cache) và backend; backend tự tạo tài khoản Admin và nạp dữ liệu mẫu (danh mục, tour, khách hàng, đơn đặt tour demo).
3. Dựng frontend bằng nginx, chuyển `/api` sang backend nên không vướng CORS.

Dừng: `docker compose down`. Xóa cả dữ liệu để chạy lại từ đầu: `docker compose down -v`.

Đổi cổng, mật khẩu hoặc bật trợ lý AI/Cloudinary: tạo file `.env` cạnh `docker-compose.yml`, ví dụ

```
WEB_PORT=3001
GEMINI_API_KEY=...
```

Danh sách biến xem ở [mục 5](#5-biến-môi-trường).

## 2. Chạy thủ công (không dùng Docker)

**Yêu cầu:** JDK 21, Maven 3.9+, Node.js 22 (tối thiểu 20.19), MariaDB 11.7+ (hoặc chạy riêng CSDL bằng Docker, xem bước 1).

### Bước 1. Tạo CSDL
Chạy script từ thư mục gốc repo (script tự tạo database `tourdulich` và 11 bảng):

```bash
mariadb -u root -p --default-character-set=utf8mb4 -e "source database/schema.sql"
```

Không có MariaDB trên máy? Chạy riêng CSDL bằng Docker rồi trỏ backend tới cổng 3307 (mật khẩu mặc định `tourdulich_root`):

```bash
docker compose up -d db
```

Dữ liệu mẫu (danh mục, tour, khách hàng, đơn demo) **tự nạp ở lần chạy backend đầu tiên** khi bảng còn trống, không cần import tay.
Muốn dùng bản sao dữ liệu đầy đủ của nhóm thì thay bước này bằng `mariadb -u root -p < database/data.sql` (đã gồm cấu trúc và dữ liệu).

### Bước 2. Backend (cổng 8080)
```bash
cd backend
cp .env.example .env        # Windows PowerShell: Copy-Item .env.example .env
# mở backend/.env, sửa DB_PASSWORD cho khớp MariaDB của bạn (nếu dùng Docker ở bước 1: tourdulich_root,
# và thêm dòng DB_URL=jdbc:mariadb://localhost:3307/tourdulich)
mvn spring-boot:run
```
Backend tự đọc `backend/.env` khi khởi động. Mọi biến đều có giá trị mặc định cho môi trường dev, chỉ đặt những gì muốn đổi.
Kiểm tra: http://localhost:8080/api/health trả `{"status":"UP"}`.

### Bước 3. Frontend (cổng 5173)
```bash
cd frontend
npm install
npm run dev
```
Mở http://localhost:5173. Vite chuyển `/api` sang `http://localhost:8080` (đổi bằng biến `API_PROXY`).

## 3. Tài khoản dùng thử

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Admin | `admin@tourdulich.local` | `Admin@123` |
| Khách hàng (demo) | `khachhang1@example.com` ... | `Demo@123` |

Khách hàng demo được tạo khi `SEED_DEMO_DATA=true` (mặc định bật ở dev và Docker). Có thể tự đăng ký tài khoản mới ngay trên website.
Thanh toán chuyển khoản QR có nút **thanh toán giả lập** để demo khi chưa nối ngân hàng (`PAYMENT_SIMULATE_ENABLED=true`).

## 4. Tài liệu API (Swagger / OpenAPI)

| Địa chỉ | Nội dung |
|---|---|
| http://localhost:8080/swagger-ui.html | Swagger UI: xem và gọi thử mọi endpoint, chia theo nhóm |
| http://localhost:8080/v3/api-docs | Đặc tả OpenAPI 3 dạng JSON (nhập được vào Postman, Insomnia) |
| [API.md](API.md) | Đặc tả bằng văn bản: quy ước, quy tắc nghiệp vụ, ví dụ dữ liệu |

Gọi thử endpoint cần đăng nhập trong Swagger UI:
1. Mở nhóm **Xác thực & tài khoản**, chạy `POST /api/auth/login` với tài khoản ở mục 3.
2. Copy giá trị `accessToken` trong kết quả (sống 30 phút; hết hạn thì gọi `POST /api/auth/refresh`).
3. Bấm nút **Authorize** ở đầu trang, dán token rồi **Authorize**. Các endpoint có ổ khóa sẽ tự gửi kèm token.

Endpoint `/api/admin/**` chỉ dành cho tài khoản Admin. Đặt `SWAGGER_ENABLED=false` để tắt tài liệu khi triển khai thật.

## 5. Biến môi trường

Đặt trong `backend/.env` (chạy thủ công) hoặc `.env` ở thư mục gốc (Docker). Mẫu đầy đủ có chú thích: [backend/.env.example](backend/.env.example).

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | `jdbc:mariadb://localhost:3306/tourdulich`, `root`, `sapassword` | Kết nối MariaDB |
| `PORT` | `8080` | Cổng backend |
| `JWT_SECRET` | chuỗi dev | Khóa ký JWT, tối thiểu 32 ký tự. **Bắt buộc đổi khi triển khai thật** |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | `admin@tourdulich.local`, `Admin@123` | Tài khoản Admin tạo ở lần chạy đầu |
| `SEED_DEMO_DATA` | `true` | Tạo khách hàng, đơn, liên hệ mẫu. Tắt khi triển khai thật |
| `REDIS_URL` | trống (tắt cache) | Bật cache Redis cho trang chủ và danh sách tour, ví dụ `redis://localhost:6379` |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Địa chỉ frontend được phép gọi API, cách nhau bằng dấu phẩy |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_UPLOAD_PRESET` | trống | Lưu ảnh tour trên Cloudinary qua upload preset (chế độ Unsigned, không cần API key). Để trống thì lưu vào thư mục `UPLOAD_DIR` |
| `GEMINI_API_KEY` | trống (tắt AI) | Bật trợ lý AI. Xem [docs/AI_CHATBOT_VA_USER_TRACKING.md](docs/AI_CHATBOT_VA_USER_TRACKING.md) |
| `MAIL_ENABLED`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | `false` | Gửi email thật (mặc định chỉ ghi log) |
| `PAYMENT_*` | tài khoản mẫu | Thông tin nhận chuyển khoản QR và webhook SePay: [docs/HUONG_DAN_THANH_TOAN_SEPAY.md](docs/HUONG_DAN_THANH_TOAN_SEPAY.md) |
| `SWAGGER_ENABLED` | `true` | Bật/tắt Swagger UI và `/v3/api-docs` |

Riêng Docker còn có: `WEB_PORT` (3000), `BACKEND_PORT` (8080), `DB_PORT` (3307), `DB_ROOT_PASSWORD` (`tourdulich_root`).

## 6. Quy ước kỹ thuật chính

- **Kiến trúc:** Controller - Service - Repository; request/response dùng DTO (record), không trả entity trực tiếp.
- **Xác thực:** JWT (access 30 phút, refresh 7 ngày), mật khẩu BCrypt, phân quyền `ROLE_CUSTOMER` / `ROLE_ADMIN`; `/api/admin/**` bắt buộc ROLE_ADMIN. Backend không dùng HTTP Session (`STATELESS`).
- **Giỏ tour:** lưu trong CSDL theo tài khoản (bảng `cart_items`), phải đăng nhập mới thêm vào giỏ; đăng nhập lại (kể cả máy khác) vẫn còn.
- **Đặt tour:** tạo đơn từ giỏ trong một transaction, khóa dòng tour để không bán quá số chỗ, giữ chỗ 15 phút chờ thanh toán (quá hạn tự hủy và trả chỗ).
- **CSDL:** do `database/schema.sql` quản lý (`ddl-auto: none`). Theo đề bài không dùng Function, Check Constraint, Stored Procedure; ràng buộc kiểm tra ở Frontend và Backend.
- **Cache:** danh mục, danh sách và chi tiết tour được cache Redis, tự xóa khi Admin sửa dữ liệu hoặc khi số chỗ thay đổi. Redis hỏng thì bỏ qua cache, trang vẫn chạy.
- **Giới hạn tần suất** theo IP (Bucket4j): đăng nhập, đăng ký 5 lần/phút, làm mới token 10 lần/phút, đặt tour 10 lần/phút; vượt thì HTTP 429.
- **Lỗi API** có định dạng chung: `{ timestamp, status, error, message, path, fieldErrors? }`. Không bao giờ trả `password` hay `passwordHash`.

## 7. Chạy kiểm thử

```bash
cd backend
mvn test
```

## 8. Xử lý sự cố

| Triệu chứng | Cách xử lý |
|---|---|
| `Access denied for user` / không kết nối được CSDL | Kiểm tra `DB_USERNAME`, `DB_PASSWORD`, `DB_URL` trong `backend/.env`; MariaDB đã chạy và đã chạy `schema.sql` chưa |
| `Unknown database 'tourdulich'` | Chưa chạy `database/schema.sql` (mục 2, bước 1) |
| Cổng 3000, 8080 hoặc 3307 đã bị chiếm khi dùng Docker | Đặt `WEB_PORT`, `BACKEND_PORT`, `DB_PORT` khác trong file `.env` |
| Muốn dữ liệu sạch như mới clone | `docker compose down -v` rồi `docker compose up --build` |
| Trợ lý AI báo chưa bật | Chưa đặt `GEMINI_API_KEY`; không ảnh hưởng các chức năng khác |
| Bật AI nhưng lỗi kiểu `VECTOR` | MariaDB dưới 11.7 không có kiểu này; dùng 11.7 trở lên (Docker dùng 11.8) |

## 9. Triển khai

Backend chạy trên Render ([render.yaml](render.yaml), `backend/Dockerfile`), frontend trên Vercel ([frontend/vercel.json](frontend/vercel.json) chuyển `/api` về backend).
CSDL MariaDB 11.7+ đặt ở nơi khác, điền vào `DB_URL`. Hướng dẫn chi tiết kèm thanh toán QR: [docs/HUONG_DAN_THANH_TOAN_SEPAY.md](docs/HUONG_DAN_THANH_TOAN_SEPAY.md).

**Trỏ frontend sang một backend khác (ví dụ backend chạy trên máy và mở ra ngoài bằng Cloudflare Tunnel):** trên Vercel vào
Settings > Environment Variables, thêm `VITE_API_URL` = địa chỉ backend (ví dụ `https://xxxx.trycloudflare.com`, không có `/` cuối), rồi Redeploy
(biến `VITE_*` được gắn vào bản build nên phải build lại). Đồng thời đặt `CORS_ALLOWED_ORIGINS` của backend gồm địa chỉ Vercel của frontend.
Bỏ trống `VITE_API_URL` thì frontend quay về cách cũ: gọi `/api` và `vercel.json` chuyển tiếp về backend. Xem [frontend/.env.example](frontend/.env.example).

## 10. Cấu trúc thư mục

```
TourDuLich/
├── backend/               Spring Boot REST API (controller, service, repository, entity, dto, security, cache, ai)
├── frontend/              React SPA (Vite), kèm Dockerfile và nginx.conf
├── database/              schema.sql (tạo CSDL), seed*.sql (dữ liệu mẫu), data.sql (bản xuất đầy đủ)
├── docs/                  Tài liệu trợ lý AI, user tracking, thanh toán SePay, báo cáo và slide
├── tools/                 scrape_fiditour.py (công cụ sinh dữ liệu tour mẫu)
├── Tài Liệu/              Đặc tả đề tài và use case
├── docker-compose.yml     Chạy toàn bộ hệ thống bằng một lệnh
├── API.md                 Đặc tả API bằng văn bản
└── render.yaml            Cấu hình triển khai backend lên Render
```
