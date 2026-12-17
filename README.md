# BT10 – JSON Web Token với Spring Boot 3 / Security 6

Bài tập môn Lập trình Web (WEBPR330479), dựa trên bài giảng `04_JWT` (slide 14 và demo slide 15–34).

> **Nhánh hiện tại: `bai1-jwt-coban` – Giai đoạn 1.** Làm lại demo `JWT_springboot3` (package `vn.iotstar`,
> thư viện **jjwt 0.12.6**, tự viết `JwtAuthenticationFilter`) và sửa các lỗi trong slide.
>
> | Nhánh | Nội dung |
> |---|---|
> | `bai1-jwt-coban` | JWT cơ bản theo slide (jjwt) – **nhánh này** |
> | `bai2-jwt-nimbus` | Thay jjwt bằng `nimbus-jose-jwt` |
> | `bai3-quanly-token-db` | Refresh token, thu hồi token lưu trong DB (sau đó gộp vào `main`) |

## 1. Công nghệ & yêu cầu môi trường

| Thành phần | Phiên bản |
|---|---|
| JDK | **21** |
| Spring Boot | 3.5.0 (Spring Security 6.5, Spring Data JPA, Thymeleaf, Validation) |
| JWT | `io.jsonwebtoken:jjwt-*` 0.12.6 – HS256 |
| Lombok | theo Spring Boot |
| CSDL | Microsoft SQL Server (driver `mssql-jdbc`), database **`BT10`**, `localhost:1433` |
| Build | Maven 3.9+ |
| Test | JUnit 5, MockMvc, H2 in-memory (chỉ dùng khi chạy `mvn test`) |

Cổng ứng dụng: **8005**.

> Nếu máy cài nhiều JDK, hãy để `JAVA_HOME` trỏ tới JDK 21 trước khi chạy Maven
> (`mvn -v` phải hiện `Java version: 21`).

## 2. Cài đặt

### 2.1 Biến môi trường (`.env`)

Mọi thông tin nhạy cảm (mật khẩu DB, secret JWT) đọc từ file `.env` ở thư mục gốc, **không** nằm trong mã nguồn.
`application.properties` nạp file này qua `spring.config.import=optional:file:.env[.properties]`.

```bash
cp .env.example .env        # rồi sửa giá trị thật
openssl rand -base64 32     # sinh JWT_SECRET_KEY (256 bit) dán vào .env
```

| Biến | Ý nghĩa |
|---|---|
| `DB_URL` | `jdbc:sqlserver://localhost:1433;databaseName=BT10;encrypt=true;trustServerCertificate=true` |
| `DB_USERNAME` / `DB_PASSWORD` | Tài khoản SQL Server Authentication |
| `JWT_SECRET_KEY` | Chuỗi Base64 ≥ 32 byte để ký HS256 |
| `JWT_EXPIRATION_TIME` | Hạn access token (ms), mặc định `3600000` = 1 giờ |
| `DEMO_USER_PASSWORD` | Nếu có, khi khởi động sẽ tự tạo tài khoản demo (nếu chưa tồn tại) |

`.env` đã được chặn trong `.gitignore`.

### 2.2 Khởi tạo database

1. SQL Server phải bật **TCP/IP cổng 1433** (SQL Server Configuration Manager) và cho phép **SQL Server Authentication**.
2. Mở **SSMS** → mở [`database_stage1.sql`](database_stage1.sql) → **F5**. Script tạo DB `BT10`, bảng `users`,
   gán ảnh mặc định cho bản ghi cũ đang có `images = NULL` và thêm tài khoản demo. Chạy lại nhiều lần vẫn an toàn.

Tài khoản demo:

| Họ tên | Email | Mật khẩu |
|---|---|---|
| Nguyễn Hoàng Phương Như | nguyenhoangphuongnhu12@gmail.com | 123456 |

### 2.3 Chạy

```bash
mvn clean test          # 11 test tích hợp (H2)
mvn spring-boot:run     # chạy với SQL Server thật
```

Mở http://localhost:8005/login → đăng nhập → tự chuyển sang http://localhost:8005/user/profile.

## 3. Danh sách API / chức năng

| Method | URL | Cần token | Mô tả | Kết quả |
|---|---|---|---|---|
| POST | `/auth/signup` | Không | Body `{email, password, fullName}` | 200 user (không có `password`); 400 dữ liệu sai; **409** email trùng |
| POST | `/auth/login` | Không | Body `{email, password}` | 200 `{token, expiresIn}`; 401 sai mật khẩu |
| GET | `/users/me` | Có | Người dùng đang đăng nhập | 200 / 401 / 403 |
| GET | `/users` hoặc `/users/` | Có | Danh sách người dùng | 200 / 401 / 403 |
| GET | `/login` | Không | Trang đăng nhập (AJAX) | HTML |
| GET | `/user/profile` | Không (dữ liệu nạp bằng AJAX có token) | Trang hồ sơ | HTML |

Gửi token qua header `Authorization: Bearer <token>`.

**Mã lỗi** (theo bảng slide 30):

| Trường hợp | Exception | HTTP |
|---|---|---|
| Sai email / mật khẩu | `BadCredentialsException` | 401 |
| Không gửi token | (entry point) | 403 |
| JWT sai chữ ký | `SignatureException` | 401 |
| JWT sai định dạng | `MalformedJwtException` | 401 |
| JWT hết hạn | `ExpiredJwtException` | 401 |
| Tài khoản bị khóa | `AccountStatusException` | 403 |
| Không đủ quyền | `AccessDeniedException` | 403 |
| Email đã tồn tại | `EmailAlreadyExistsException` | 409 |
| Dữ liệu đầu vào sai | `MethodArgumentNotValidException` | 400 |

## 4. Sơ đồ luồng hoạt động

```mermaid
sequenceDiagram
    autonumber
    participant B as Trình duyệt (mainjs.js)
    participant F as JwtAuthenticationFilter
    participant C as Controller
    participant S as JwtService / AuthenticationService
    participant DB as SQL Server (BT10.users)

    B->>C: POST /auth/login {email, password}
    C->>S: authenticate()
    S->>DB: findByEmail + so khớp BCrypt
    alt sai thông tin
        S-->>B: 401 BadCredentials
    else đúng
        S-->>C: User
        C->>S: generateToken (HS256, exp = 1h)
        C-->>B: 200 {token, expiresIn}
        Note over B: lưu localStorage.token
    end

    B->>F: GET /users/me + Authorization: Bearer token
    alt không có header
        F->>C: chuyển tiếp chưa xác thực
        C-->>B: 403 Forbidden
    else có token
        F->>S: verify chữ ký + exp
        alt token lỗi / hết hạn
            S-->>B: 401 (GlobalExceptionHandler)
        else hợp lệ
            F->>DB: loadUserByUsername(email)
            F->>C: SecurityContext = User
            C-->>B: 200 thông tin người dùng
        end
    end
```

## 5. Điểm khác so với slide/tài liệu mẫu

| # | Lỗi trong slide | Đã sửa |
|---|---|---|
| 1 | Slide 16: `images` khai báo `nullable = false` nhưng `signup` (slide 19) không gán → lỗi INSERT | Gán `/images/avatar.svg` (có file thật trong `static/images`); script SQL và `DataInitializer` vá các bản ghi cũ đang `NULL` |
| 2 | Slide 20: `buildToken` ghi cứng hạn **30 giờ**, bỏ qua tham số `expiration`; slide 21 đặt tên key `secretkey`, còn `@Value` đọc `secret-key` | Dùng `security.jwt.expiration-time` = 3600000 ms (1 giờ); thống nhất tên `security.jwt.secret-key` |
| 3 | Slide 28–29: JSON trả về lộ hash BCrypt của mật khẩu | `@JsonIgnore` trên `password` (ẩn luôn các thuộc tính phụ của `UserDetails`) |
| 4 | Slide 27: `@GetMapping("/")` trong `/users` → `GET /users` không khớp (Spring Boot 3 đã bỏ so khớp dấu `/` ở cuối) | Map cả `""` và `"/"` |
| 5 | Slide 27/29: `/users/me` ép kiểu `(User) getPrincipal()` (lỗi `ClassCastException` khi chưa đăng nhập); slide 29 gọi sai URL `/user/me` | Dùng `@AuthenticationPrincipal User`; URL đúng là `/users/me` |
| 6 | Slide 30: code trả **403** cho JWT sai chữ ký/hết hạn, ngược với bảng (401); slide 31: token sai định dạng ra **500** | Trả mã đúng theo bảng: sai mật khẩu/token lỗi/hết hạn → 401; thiếu token → 403; tài khoản khóa/không đủ quyền → 403 |
| 7 | Slide 33 `mainjs.js`: gọi `/users/me` ở mọi trang (kể cả trang login → luôn báo lỗi); `error: function()` nhưng lại dùng `e`; không có phần tử `#feedback` | Chỉ gọi ở trang profile; khai báo `error: function(e)`; thêm `#feedback` vào cả 2 trang; dùng `.text()` thay `.html()` để tránh XSS |
| 8 | Slide 24/34: `AntPathRequestMatcher` đã deprecated từ Security 6.5 | Dùng pattern dạng chuỗi trong `requestMatchers(...)` |
| 9 | Đăng ký email trùng → lỗi ràng buộc UNIQUE → 500 | Kiểm tra trước, đồng thời bắt `DataIntegrityViolationException` → **409 Conflict** |
| + | Slide 21: mật khẩu DB và secret JWT ghi thẳng trong `application.properties` (secret đã công khai trên slide) | Chuyển sang `.env`; secret sinh ngẫu nhiên 256 bit |
| + | Slide 23: `HandlerExceptionResolver` có 2 bean → không khởi động được | `@Qualifier("handlerExceptionResolver")` |
| + | Slide 16: `GenerationType.AUTO` trên SQL Server sinh thêm bảng sequence | `GenerationType.IDENTITY` |
| + | Slide 22: `new DaoAuthenticationProvider()` (constructor rỗng) đã deprecated | `new DaoAuthenticationProvider(userDetailsService())` |
| + | Slide 30: `exception.printStackTrace()` | Dùng logger, chỉ log lỗi 500 không xác định |
| + | Slide 4: `"alg": "HS246"` | Đúng là `HS256` |
| + | Slide 32: giao diện chỉ có form và tên người dùng, dùng 2 bản Bootstrap khác nhau qua CDN | Giữ nguyên các `id` của slide (`#email`, `#password`, `#Login`, `#images`, `#profile`, `#logout`, `#feedback`) nhưng làm lại giao diện sáng (trắng – xanh ngọc – đen than) bằng CSS riêng, không phụ thuộc Bootstrap; input group thống nhất, chống lỗi nền khi trình duyệt autofill; jQuery có kiểm tra SRI |

### Giao diện

- **`/login`**: cột trái ghi thông tin học phần (Lập trình Web – WEBPR330479, HCMUTE, ThS. Nguyễn Hữu Trung, BT10)
  và minh họa cấu trúc `header.payload.signature`; cột phải có tab Đăng nhập / Đăng ký.
- **`/user/profile`**: thẻ hồ sơ (`GET /users/me`), thẻ access token (đếm ngược, header/payload đã giải mã),
  **Bảng kiểm thử API & Xử lý ngoại lệ** (demo slide 28–32) và danh sách người dùng (`GET /users`).
  Mỗi nút trong bảng kiểm thử gửi request AJAX thật; kết quả hiện trong khung kiểu Postman (method + URL + Send,
  tab Authorization/Bearer Token sửa tay được, `401 Unauthorized · ms · B`, body Pretty JSON có số dòng, tab Headers):

  | Nút | Request | Kỳ vọng |
  |---|---|---|
  | Thông tin của tôi | `GET /users/me` + Bearer token | 200 |
  | Danh sách người dùng | `GET /users` + Bearer token | 200 |
  | Không gửi token | `GET /users/me` | 403 |
  | Token sai định dạng | `Bearer dfdfdfdfd` | 401 (slide 31 trả 500) |
  | Token sai chữ ký | sửa 5 ký tự cuối signature | 401 |
  | Token hết hạn (tự sửa `exp`) | payload `exp` lùi 1 giờ, giữ chữ ký cũ | 401 – client không thể tự tạo token hết hạn hợp lệ |
  | Làm mới token / Token đã bị thu hồi / Đăng xuất tất cả | `/auth/refresh`, `/auth/logout`, `/auth/logout-all` | Có ở nhánh `bai3-quanly-token-db`; ở nhánh này trả 404 kèm ghi chú |

### Rủi ro XSS khi lưu token trong `localStorage`

Slide 33 lưu JWT trong `localStorage`. Bất kỳ đoạn JavaScript nào chạy trên trang (do lỗi XSS hoặc thư viện CDN bị chiếm quyền)
đều đọc được `localStorage.token` và gửi token ra ngoài; kẻ tấn công dùng token đó cho tới khi hết hạn, và
**không thể thu hồi** vì JWT là stateless. Giai đoạn 1 giảm rủi ro bằng cách: hạn token ngắn (1 giờ), render dữ liệu
bằng `.text()` thay vì `.html()`, dùng `integrity` (SRI) cho Bootstrap. Giai đoạn 3 sẽ giữ access token ngắn hạn
trong `localStorage` nhưng chuyển refresh token sang cookie `HttpOnly` (JavaScript không đọc được) và thêm cơ chế thu hồi.

## 6. Kịch bản kiểm thử

### 6.1 Test tự động – `mvn clean test`

[`AuthFlowIntegrationTest`](src/test/java/vn/iotstar/AuthFlowIntegrationTest.java) (11 test): signup trả ảnh mặc định
và không lộ mật khẩu; email trùng → 409; dữ liệu sai → 400; sai mật khẩu → 401; token hết hạn sau đúng 1 giờ;
thiếu token → 403; có token → `/users/me`, `/users`, `/users/` trả 200; token sai định dạng / sai chữ ký / hết hạn → 401;
trang view và ảnh tĩnh truy cập công khai.

### 6.2 Postman

Import [`postman/BT10_JWT.postman_collection.json`](postman/BT10_JWT.postman_collection.json), chạy **Run collection**
theo thứ tự 01 → 10 (bước 04 tự lưu token vào biến `{{token}}`).

Ảnh chụp cần chuẩn bị khi nộp:

1. `POST /auth/signup` – 200 (không có trường `password`) và lần 2 – 409.
2. `POST /auth/login` – 200 có `token`, `expiresIn: 3600000`; sai mật khẩu – 401.
3. `GET /users/me` không token – 403; có Bearer token – 200.
4. `GET /users` và `GET /users/` – 200.
5. Token `dfdfdfdfd` – 401 (slide 31 ra 500).
6. Trình duyệt: `/login` (thử sai mật khẩu → thông báo lỗi; tab Đăng ký) → `/user/profile` hiển thị
   thẻ hồ sơ, thẻ access token và bảng `GET /users`; bấm Đăng xuất quay về `/login`.
7. Bảng kiểm thử API trên `/user/profile`: chụp khung kết quả của từng nút (200 / 403 / 401).
8. Bảng `users` trong SSMS (cột `password` là hash BCrypt).

## Cấu trúc thư mục

```
vn.iotstar
├── configs       ApplicationConfiguration (B5), SecurityConfiguration (B7), DataInitializer
├── controllers   AuthenticationController (/auth), UserController (/users), ViewController (B10)
├── entity        User (B2)
├── exceptions    GlobalExceptionHandler (B10), EmailAlreadyExistsException
├── filter        JwtAuthenticationFilter (B6)
├── models        LoginUserModel, RegisterUserModel, LoginResponse (B3)
├── repository    UserRepository (B4)
└── services      JwtService, AuthenticationService, UserService (B4)
resources
├── templates     login.html, profile.html
└── static        css/app.css, js/mainjs.js, images/avatar.svg
```
