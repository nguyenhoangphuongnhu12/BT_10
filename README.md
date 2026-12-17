# BT10 – Xác thực bằng JSON Web Token

Bài tập môn Lập trình Web (WEBPR330479). Ứng dụng Spring Boot đăng ký, đăng nhập và bảo vệ API bằng JWT, kèm giao diện web gọi API qua AJAX.

**Bài 3 – Quản lý token trong database:** refresh token xoay vòng, thu hồi token, đăng xuất tất cả thiết bị.

| Nhánh | Nội dung |
|---|---|
| `bai1-jwt-coban` | JWT cơ bản với jjwt |
| `bai2-jwt-nimbus` | JWT với nimbus-jose-jwt |
| `bai3-quanly-token-db`, `main` | Refresh token và thu hồi token lưu trong database |

## Công nghệ

- JDK 21, Maven 3.9+
- Spring Boot 3.5.0, Spring Security 6, Spring Data JPA, Thymeleaf, Lombok
- nimbus-jose-jwt 10.11.1 (HS256)
- Microsoft SQL Server, database `BT10`

## Cài đặt và chạy

1. Bật TCP/IP cổng 1433 và SQL Server Authentication cho SQL Server.
2. Mở SSMS, chạy [`database_stage1.sql`](database_stage1.sql) rồi [`database_stage3.sql`](database_stage3.sql).
3. Sao chép `.env.example` thành `.env` ở thư mục gốc và điền giá trị thật:

   | Biến | Ý nghĩa |
   |---|---|
   | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Kết nối SQL Server |
   | `JWT_SECRET_KEY` | Khóa ký token, Base64 tối thiểu 32 byte (`openssl rand -base64 32`) |
   | `JWT_EXPIRATION_TIME` | Hạn access token, mặc định 1 giờ |
   | `JWT_ISSUER` | Đơn vị phát hành token |
   | `REFRESH_TOKEN_EXPIRATION_TIME` | Hạn refresh token, mặc định 7 ngày |
   | `REFRESH_COOKIE_SECURE` | Đặt `true` khi chạy HTTPS |
   | `DEMO_USER_PASSWORD` | Mật khẩu tài khoản demo được tạo tự động nếu chưa có |

4. Chạy ứng dụng từ thư mục gốc:

   ```bash
   mvn spring-boot:run
   ```

5. Mở http://localhost:8005/login và đăng nhập bằng tài khoản demo:

   | Họ tên | Email | Mật khẩu |
   |---|---|---|
   | Nguyễn Hoàng Phương Như | nguyenhoangphuongnhu12@gmail.com | 123456 |

## API

| Method | URL | Cần token | Mô tả |
|---|---|---|---|
| POST | `/auth/signup` | Không | Đăng ký |
| POST | `/auth/login` | Không | Đăng nhập, trả về access token và cookie refresh token |
| POST | `/auth/refresh` | Cookie | Cấp cặp token mới |
| POST | `/auth/logout` | Không | Đăng xuất thiết bị hiện tại |
| POST | `/auth/logout-all` | Có | Đăng xuất tất cả thiết bị |
| GET | `/users/me` | Có | Thông tin người dùng đang đăng nhập |
| GET | `/users` | Có | Danh sách người dùng |

Gửi token qua header `Authorization: Bearer <token>`.

| Mã lỗi | Trường hợp |
|---|---|
| 400 | Dữ liệu gửi lên không hợp lệ |
| 401 | Sai email/mật khẩu; token sai, hết hạn hoặc đã bị thu hồi |
| 403 | Không gửi token; không đủ quyền; tài khoản bị khóa |
| 409 | Email đã được đăng ký |

## Kiểm tra token

Token được kiểm tra theo thứ tự: định dạng → thuật toán HS256 → chữ ký → hạn dùng → đơn vị phát hành → danh sách thu hồi. Sai ở bước nào thì trả 401 ngay tại bước đó.

## Quản lý token

- Access token sống 1 giờ. Refresh token sống 7 ngày, nằm trong cookie `HttpOnly`, `SameSite=Strict`; database chỉ lưu bản băm SHA-256.
- Mỗi refresh token chỉ dùng được một lần. Nếu token cũ bị dùng lại, toàn bộ phiên đăng nhập đó bị thu hồi.
- Đăng xuất sẽ đưa access token vào danh sách thu hồi, nên token đã lộ cũng không dùng tiếp được.
- Token hết hạn được tự động xóa khỏi database mỗi giờ.

## Lưu ý bảo mật

Access token lưu trong `localStorage` nên có thể bị đánh cắp nếu trang dính lỗi XSS. Ứng dụng giảm rủi ro bằng cách giới hạn token trong 1 giờ, cho phép thu hồi token, để refresh token trong cookie mà JavaScript không đọc được, và hiển thị dữ liệu người dùng dạng văn bản thuần. Tuy vậy, mã độc đang chạy trong trang vẫn có thể gọi API thay người dùng, nên chống XSS vẫn là việc chính.

## Kiểm thử

- Test tự động (37 test): `mvn clean test`
- Postman: import [`postman/BT10_JWT.postman_collection.json`](postman/BT10_JWT.postman_collection.json) rồi chạy lần lượt từ trên xuống.
- Trên web: khu vực **Kiểm thử API** ở trang hồ sơ, bấm từng nút để xem mã HTTP và JSON trả về.
