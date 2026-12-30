# NMQ Cinema

Website NMQ Cinema sử dụng React/Vite, Spring Boot và MySQL 8.0. Ứng dụng có đăng ký/đăng nhập bằng session cookie và BCrypt; khách hàng xem phim ở trang chủ và mở không gian tài khoản qua liên kết tên tài khoản, nhân viên và quản trị viên có trang riêng.

## Chạy local

Yêu cầu: Docker Desktop (hoặc Docker Engine) và Docker Compose.

1. Sao chép `.env.example` thành `.env` và đổi các mật khẩu mặc định.
2. Tại thư mục gốc, chạy `docker compose up --build`.
3. Mở `http://localhost:8080`.

Để chạy riêng giao diện, dùng `docker compose up --build frontend`; mở `http://localhost:8080` (hoặc cổng đặt trong `APP_PORT`). Để chạy cả các dịch vụ, dùng `docker compose up --build`.

Để tắt ứng dụng, chạy `docker compose down`. Dữ liệu MySQL 8.0 được giữ trong volume `mysql_data_80`.

MySQL được mở chỉ trên máy local tại `127.0.0.1:3307` (có thể đổi bằng `MYSQL_PORT` trong `.env`) để kết nối từ MySQL Workbench hoặc DBeaver. Dùng schema `cinema_manager`, username/password `MYSQL_USER` và `MYSQL_PASSWORD` trong `.env`. SQL Server Management Studio không kết nối trực tiếp tới MySQL.

## Phát triển frontend riêng

```powershell
cd frontend
npm install
npm run dev
```

Vite proxy `/api` tới Spring Boot tại `http://localhost:8080` mặc định. Đặt biến `BACKEND_URL` nếu backend chạy ở địa chỉ khác.

Để xem trước giao diện mà không cần backend, chạy chế độ mock (dữ liệu giả trong `mock/demo.js`):

```powershell
npm run dev:mock
```

Ứng dụng mở tại `http://localhost:5173`.

Kiểm thử và build giao diện:

```powershell
npm test          # chế độ watch
npx vitest run    # chạy một lần
npm run build
```

Cấu trúc thư mục `frontend/src`:

- `pages/` — các trang: `HomePage`, `MovieDetailPage`, `AuthPage`, `PolicyPage`, `PaymentPage`, `Dashboard`.
- `components/` — thành phần dùng chung: `Header`, `SiteFooter`, `FilterMenu`, `MovieCard`, `BrandMark`, `ChatWidget`, `PaymentCheckout`, `PaymentProviderOptions`.
- `workspaces/` — không gian làm việc theo vai trò: `CustomerWorkspace`, `StaffWorkspace`, `AdminWorkspace`.
- `lib/` — tiện ích: `api.js`, `roles.js`, `movie.js`, `seatMap.js`, `paymentPresentation.js`.
- `data/` — nội dung trang chính sách (`policyPages.js`).
- `styles/` — CSS tách theo miền: `tokens.css`, `base.css`, `layout.css`, `pages.css`, `workspaces.css`, `chat.css`, `responsive.css`.
- `__tests__/` — kiểm thử Vitest.

Giao diện dùng thương hiệu NMQ Cinema, logo chữ Q hình tròn và email liên hệ/quảng cáo `hello@nmqcinema.vn` hiển thị ở footer và dòng thông báo trên hero trang chủ.

## API

API dùng session cookie `JSESSIONID` và CSRF. Gọi `GET /api/auth/csrf` trước các request `POST`, `PUT`, `PATCH`, `DELETE`, giữ cookie và gửi lại token bằng header `X-XSRF-TOKEN`.

### Xác thực

- `POST /api/auth/register`: gửi yêu cầu đăng ký CUSTOMER, sinh OTP 6 chữ số hiệu lực 10 phút và gửi tới email; tài khoản chưa được tạo cho tới khi xác thực email. Dữ liệu chờ lưu trong `pending_registrations` (mật khẩu và OTP đều băm BCrypt), trả HTTP 202.
- `POST /api/auth/register/verify` với `{ "email": "...", "otp": "123456" }`: xác thực email, tạo tài khoản CUSTOMER và gán role, sau đó mới có thể đăng nhập.
- `POST /api/auth/register/resend` với `{ "email": "..." }`: gửi lại OTP đăng ký (tối đa một lần mỗi phút).
- `POST /api/auth/login`: đăng nhập bằng email hoặc số điện thoại trong trường `email` cùng `password`.
- `GET /api/auth/me`, `POST /api/auth/logout`, `GET /api/auth/csrf`.
- `POST /api/auth/password-reset/request` với `{ "email": "..." }`; OTP có hiệu lực 3 phút.
- `POST /api/auth/password-reset/confirm` với `{ "email": "...", "otp": "123456", "newPassword": "..." }`.

Ở Compose phát triển local, `MAIL_ENABLED=false` và `OTP_LOG_ENABLED=true`, OTP chỉ ghi trong log backend để tiện thử (không trả về response). Không bật ghi OTP vào log trên môi trường public. Để gửi OTP qua Gmail, đặt `MAIL_ENABLED=true`, `OTP_LOG_ENABLED=false`, `MAIL_HOST=smtp.gmail.com`, `MAIL_PORT=587`, `MAIL_USERNAME`, `MAIL_PASSWORD` là Google App Password và `MAIL_FROM` trong `.env`. Không dùng mật khẩu đăng nhập Gmail thông thường.

### Khách hàng

- Phim: `GET /api/customer/movies?query=...&status=NOW_SHOWING`, `GET /api/customer/movies/{movieId}`, `POST /api/customer/movies/{movieId}/view`. Lưu phim yêu thích: `GET /api/customer/movies/favorites`, `POST /api/customer/movies/{movieId}/favorite`, `DELETE /api/customer/movies/{movieId}/favorite`.
- Lịch/ghế: `GET /api/customer/showtimes?movieId=1&date=2026-12-01`, `GET /api/customer/showtimes/{showtimeId}/seats`. Thời gian tạo suất chiếu gửi theo ISO-8601 kèm offset, ví dụ `2026-12-01T19:00:00+07:00`; backend lưu UTC.
- Đặt vé: `POST /api/customer/bookings` với `{ "showtimeId": 1, "seatIds": [1, 2] }`; `GET /api/customer/bookings`, `GET /api/customer/bookings/{id}`, `DELETE /api/customer/bookings/{id}`. Mỗi đơn giữ ghế 10 phút; tác vụ nền tự giải phóng ghế hết hạn.
- Vé: `GET /api/customer/tickets`.
- Thanh toán đặt vé: tạo giao dịch bằng `POST /api/customer/bookings/{bookingId}/payments` với `{ "provider": "MOMO" }`, `{ "provider": "ZALOPAY" }` hoặc `{ "provider": "SEPAY" }`. Vé chỉ được phát hành sau khi callback có chữ ký hợp lệ xác nhận thanh toán. `GET /api/customer/payments/{paymentId}` dùng để kiểm tra trạng thái.

### Nhân viên

- Tra vé bằng mã vé, mã đặt chỗ hoặc số điện thoại: `GET /api/staff/tickets/search?query=...`.
- Check-in một lần: `POST /api/staff/check-ins` với `{ "ticketCode": "TK-..." }`. Check-in chỉ được mở từ 30 phút trước giờ chiếu đến khi suất chiếu kết thúc.
- Ca làm: `POST /api/staff/shifts/start` với `{ "cinemaId": 1 }`; kết thúc bằng `POST /api/staff/shifts/end`.
- Bán vé tại quầy trong ca làm: chọn suất chiếu/ghế rồi gửi `POST /api/staff/sales` với `{ "showtimeId": 1, "seatIds": [1, 2], "buyerName": "Nguyen Van A", "buyerPhone": "0900000000" }`. Bước này chỉ giữ ghế 10 phút và tạo đơn chờ; chưa thu tiền hoặc phát hành vé. Sau đó xác nhận tiền mặt bằng `POST /api/staff/sales/{bookingId}/cash-confirmation`, hoặc tạo thanh toán QR bằng `POST /api/staff/sales/{bookingId}/payments` với `{ "provider": "MOMO" }` hay `{ "provider": "ZALOPAY" }`. Thanh toán QR chỉ hoàn tất sau callback đã xác minh; kiểm tra trạng thái bằng `GET /api/staff/sales/{bookingId}/payments/{paymentId}`. Khách mua tại quầy không cần tài khoản.

### Quản trị viên

- Tài khoản: `GET /api/admin/users`, `GET /api/admin/customers`, `PATCH /api/admin/users/{userId}/status` với `{ "locked": true }` hoặc `false`. Khóa tài khoản sẽ hủy các lượt giữ ghế chưa thanh toán.
- Nhân viên: `GET /api/admin/staff`, `POST /api/admin/staff`, `PUT /api/admin/staff/{userId}`. Mật khẩu tạm chỉ được trả về một lần khi tạo nhân viên; phân quyền STAFF và tạo hồ sơ nhân viên được thực hiện cùng lúc.
- Phim: `GET/POST /api/admin/movies`, `PUT/DELETE /api/admin/movies/{movieId}`. Khi thêm/sửa, chọn ngày bắt đầu và kết thúc chiếu thay vì trạng thái. Backend tự tính trạng thái: trước ngày bắt đầu là sắp chiếu, trong cả hai ngày biên của khoảng chiếu là đang chiếu, sau ngày kết thúc là đã hết đợt chiếu. Phim chưa có khoảng chiếu sẽ ở trạng thái “Chưa xếp lịch chiếu” và không xuất hiện trong danh sách đặt vé; quản trị viên cần thêm khoảng ngày. Dữ liệu genre, đạo diễn, diễn viên gửi cùng nội dung phim.
- Ảnh/video: `POST /api/admin/media` dạng `multipart/form-data` với field `file`; trả về URL để gán vào `posterUrl` hoặc `trailerUrl`. Ảnh tối đa 10 MB, video tối đa 100 MB. Khi cấu hình `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` (và tùy chọn `CLOUDINARY_FOLDER`) trong `.env`, tệp được tải lên Cloudinary và trả URL HTTPS; nếu chưa cấu hình, tệp được lưu trong volume `media_uploads` như trước.
- Rạp/phòng/ghế: `GET/POST /api/admin/cinemas`, `PUT /api/admin/cinemas/{id}`; `GET/POST /api/admin/auditoriums`, `GET/PUT /api/admin/auditoriums/{id}`, `GET /api/admin/auditoriums/{id}/seats`, `PUT /api/admin/seats/{seatId}/type`. Khi tạo phòng, gửi `cinemaId`, số hàng/cột và danh sách `vipSeats` (ví dụ `["A1", "A2"]`).
- Suất chiếu: `GET/POST /api/admin/showtimes`, `DELETE /api/admin/showtimes/{id}` để hủy. API từ chối lịch trùng trong cùng phòng; suất đã bán vé không thể bị hủy qua thao tác này.
- Báo cáo: `GET /api/admin/reports/revenue?from=2026-11-01&to=2026-11-30`, gồm tổng doanh thu, theo ngày và theo phim. Báo cáo chỉ tính giao dịch vé rạp thành công; giao dịch chuyển nhượng demo không được tính là doanh thu rạp.

Trang đăng nhập điều hướng khách hàng về trang chủ, nhân viên tới `/staff` và quản trị viên tới `/admin`. Khách hàng có thể mở `/customer` từ liên kết tên tài khoản trên trang chủ để quản lý đặt vé, vé và phim yêu thích. API dưới `/api/customer/**`, `/api/staff/**` và `/api/admin/**` được bảo vệ tương ứng. Tạo nhân viên bằng API quản trị sẽ tự gán STAFF và tạo hồ sơ nhân viên; tài khoản ADMIN khởi tạo/cấp role riêng trong database. Form đăng ký công khai chỉ cấp CUSTOMER.
Khi backend khởi động, các role chuẩn được tạo nếu chưa có; tài khoản cũ chưa được gán role sẽ được gán CUSTOMER. Các role đã gán cho tài khoản hiện hữu được giữ nguyên.

Để cấp role cho tài khoản đã đăng ký, kết nối MySQL và chạy câu lệnh sau (đổi email và role code phù hợp):

```sql
INSERT IGNORE INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u
JOIN roles r ON r.role_code = 'ADMIN'
WHERE u.email = 'admin@example.com';
```

Role hợp lệ là `CUSTOMER`, `STAFF` hoặc `ADMIN`. Không thêm lựa chọn role vào biểu mẫu đăng ký công khai.

Giao diện đã nối với các API nghiệp vụ:

- Khách chưa đăng nhập vẫn xem/tìm phim, xem trang chi tiết phim, trailer, lịch chiếu và sơ đồ ghế. Trang chủ có bộ lọc trạng thái phim; sau đăng nhập khách hàng trở về trang chủ, còn liên kết tên tài khoản mở trang riêng để quản lý vé và phim yêu thích.
- Nhân viên tra cứu vé, check-in, bắt đầu/kết thúc ca làm và bán vé tại quầy cho khách không có tài khoản. Khi bắt đầu ca, chọn rạp được quản trị viên phân công.
- Quản trị viên thêm/sửa/xóa phim, tạo rạp/phòng/sơ đồ ghế/suất chiếu, xem và khóa/mở khóa tài khoản, tạo nhân viên và xem báo cáo doanh thu.

Trang chủ đọc danh mục phim từ database; vì vậy khi database chưa có phim, trang sẽ hiển thị trạng thái rỗng thay vì dữ liệu giả. Quản trị viên cần tạo phim, rạp, phòng và suất chiếu trước khi khách có thể đặt vé. Phòng mới mặc định có sơ đồ 5 hàng × 6 ghế (30 ghế); có thể chỉnh kích thước khi tạo. Form phim có ô nhập URL poster/trailer và nút tải ảnh poster lên (gọi `POST /api/admin/media`).

## GitHub và triển khai server

Đẩy mã nguồn lên GitHub và dùng nhánh `main`; workflow `.github/workflows/deploy.yml` chạy test/build, đẩy hai image lên GitHub Container Registry (GHCR) rồi cập nhật server qua SSH.

Trên Linux server, cài Docker Engine + Compose plugin, tạo thư mục deploy và file `.env` trong đó với `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD` và `APP_PORT`. Dùng mật khẩu mạnh; chỉ mở cổng HTTP/HTTPS cần thiết và cấu hình HTTPS bằng reverse proxy/TLS khi public Internet.

Thêm các GitHub Actions secrets sau:

- `SERVER_HOST`: hostname/IP của server.
- `SERVER_USER`: tài khoản SSH có quyền chạy Docker.
- `SERVER_SSH_KEY`: private key SSH dành riêng cho deploy.
- `SERVER_DEPLOY_PATH`: đường dẫn thư mục deploy trên server (ví dụ `/opt/cinema-manager`).

Đảm bảo package GHCR được phép tải bởi server (package public hoặc cấu hình đăng nhập registry phù hợp). Workflow đưa `docker-compose.prod.yml` lên server; `.env` phải được tạo thủ công trên server và không commit lên Git. Hãy dùng runner GitHub-hosted và key được giới hạn quyền phù hợp. Workflow deploy hiện dùng cổng HTTP mặc định 80; đặt `APP_PORT` nếu server dùng cổng khác.

Khi deploy, workflow đăng nhập GHCR trên server bằng token của GitHub Actions, kéo image mới và chạy `docker compose -f docker-compose.prod.yml up -d --remove-orphans` trong thư mục `SERVER_DEPLOY_PATH` (ví dụ `/opt/cinema-manager`).

### Thanh toán MoMo và ZaloPay

Mặc định backend gọi cổng **sandbox** của MoMo và ZaloPay để hiển thị QR thanh toán thử. Cấu hình các biến sau trong `.env` cục bộ hoặc file `.env` trên server; không gửi khóa bí mật qua chat và không commit chúng:

- MoMo: `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`.
- ZaloPay: `ZALOPAY_APP_ID`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2`. Với tài khoản trial sandbox công khai của ZaloPay có thể dùng `ZALOPAY_APP_ID=554` cùng khóa trial; khi triển khai chính thức phải thay bằng khóa của merchant.
- Endpoint mặc định (có thể ghi đè bằng biến môi trường):
  - `MOMO_CREATE_URL=https://test-payment.momo.vn/v2/gateway/api/create`
  - `MOMO_QUERY_URL=https://test-payment.momo.vn/v2/gateway/api/query`
  - `ZALOPAY_CREATE_URL=https://sb-openapi.zalopay.vn/v2/create`
  - `ZALOPAY_QUERY_URL=https://sb-openapi.zalopay.vn/v2/query`
- Khi có merchant account production, đặt lại các biến endpoint thành `https://payment.momo.vn/v2/gateway/api/create` / `/query` (MoMo) và `https://openapi.zalopay.vn/v2/create` / `/query` (ZaloPay) cùng khóa production.
- `PAYMENT_PUBLIC_BASE_URL`: URL public của ứng dụng, ví dụ `https://cinema.example.com` (không thêm `/` cuối). URL này cần truy cập được từ Internet để MoMo gọi `/api/payments/momo/ipn` và ZaloPay gọi `/api/payments/zalopay/callback`.
- `PAYMENT_SIMULATION_ENABLED`: đặt `false` ở production để tắt endpoint mô phỏng thanh toán. Compose production mặc định đã tắt, Compose local mặc định bật.
- SePay (chuyển khoản QR VietQR): `SEPAY_BANK_CODE` (ví dụ `Vietcombank`), `SEPAY_ACCOUNT_NUMBER`, `SEPAY_ACCOUNT_HOLDER`, `SEPAY_WEBHOOK_API_KEY` (API Key của webhook tạo trong SePay). Trong SePay tạo webhook trỏ tới `<PAYMENT_PUBLIC_BASE_URL>/api/payments/sepay/webhook`, chọn xác thực **API Key**. Mã chuyển khoản có dạng `SP<bookingId><token>` và được ghi rõ trên màn hình thanh toán; webhook chỉ xác nhận giao dịch `in` có mã này và số tiền khớp.

Có thể demo SePay không cần chuyển tiền thật: bật **Test Mode** trên my.sepay.vn, tạo webhook Test Mode với API key riêng, tạo đơn trên web rồi vào **Giao dịch → Mô phỏng giao dịch**, nhập đúng số tiền và nội dung `SP...` để SePay bắn webhook về backend. Nếu tài khoản chưa bật Test Mode, dùng nút **Gửi thử** trong webhook hoặc chuyển khoản thật một khoản nhỏ với nội dung là mã `SP...`.

Callback không thể đến `localhost` từ sandbox bên ngoài. Giá trị mặc định trong Compose chỉ giúp ứng dụng khởi động; cần đặt URL public trước khi thử thanh toán. Môi trường provider, thông tin đăng nhập và callback cần được thiết lập trong dashboard sandbox theo hướng dẫn mới nhất của MoMo/ZaloPay. Việc thanh toán sandbox chưa xác minh được đến đầu-cuối nếu chưa có thông tin sandbox hợp lệ.

## Trợ lý AI (chatbot)

Widget chat trong không gian khách hàng gọi `POST /api/customer/chat`; backend gọi Ollama đặt ở máy khác qua các biến môi trường:

- `OLLAMA_BASE_URL`: URL backend truy cập được tới Ollama, không có `/` cuối. Nên dùng Cloudflare named tunnel (ví dụ `https://ollama.<domain>`) để URL cố định; quick tunnel `trycloudflare.com` sẽ đổi URL mỗi lần chạy lại. Để trống thì chatbot báo chưa được cấu hình.
- `OLLAMA_MODEL`: tên model, mặc định `qwen2.5:3b`.
- `CHAT_MAX_HISTORY_MESSAGES`: số tin nhắn gần nhất gửi kèm vào model, mặc định `10`.

Chatbot tư vấn phim/lịch chiếu/ghế từ dữ liệu thật và chỉ giữ ghế (10 phút) sau khi khách xác nhận rõ ràng; thanh toán vẫn thực hiện ở mục **Đơn đặt vé** như bình thường. Các bảng `chat_conversations`, `chat_messages`, `chat_actions` được tạo bởi `schema.sql` khi backend khởi động, hoặc chạy `data/cinema_manager_upgrade.sql` trên database đã có.

## Cấu hình database

Backend lấy kết nối từ `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`; Hibernate cập nhật các bảng JPA và `schema.sql` tạo các bảng nghiệp vụ còn thiếu theo cách idempotent khi ứng dụng khởi động. Khi backend khởi động, migration bổ sung cột khoảng chiếu nếu thiếu và xóa cột trạng thái cũ `movies.status` cùng index liên quan. Các phim cũ chưa có khoảng chiếu sẽ được đánh dấu “Chưa xếp lịch chiếu” cho đến khi quản trị viên cập nhật ngày bắt đầu/kết thúc. Không cần reset volume hay xóa database để cập nhật. Cấu hình test dùng H2 riêng; chạy kiểm tra bằng `cd backend/cinema_management; .\mvnw.cmd test`.

Compose dùng image `mysql:8.0` và volume `mysql_data_80`. Khi MySQL khởi tạo một volume trống lần đầu, Compose nạp `data/cinema_manager_schema.sql` trước rồi nạp `data/cinema_manager_sample_data.sql`. MySQL chỉ chạy các script trong `/docker-entrypoint-initdb.d` khi thư mục dữ liệu còn trống; với volume đã tồn tại, việc khởi động lại không chạy lại các script này và không ghi đè dữ liệu. Backend vẫn cập nhật schema nghiệp vụ còn thiếu khi khởi động.

Trước khi triển khai phiên bản có bán vé tại quầy lên database đã tồn tại, hãy sao lưu database và chạy migration bổ sung từ thư mục gốc repository trên Linux server (đảm bảo `.env` đặt `MYSQL_DATABASE=cinema_manager`):

```bash
docker compose exec -T mysql sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"' < data/cinema_manager_upgrade.sql
```

Sau khi lệnh hoàn tất thành công, mới triển khai/cập nhật backend. Script có thể chạy lại và giữ nguyên các đơn/vé hiện có; không xóa volume hoặc khởi tạo lại database.

MySQL không hỗ trợ mở trực tiếp volume đã khởi tạo bằng 8.4 trên 8.0. Khi chuyển phiên bản, cần dump bằng MySQL 8.4 rồi import vào volume 8.0 mới; giữ volume cũ cho tới khi xác minh dữ liệu và ứng dụng hoạt động bình thường.
