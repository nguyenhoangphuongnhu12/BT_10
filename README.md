# BT10 – JSON Web Token với Spring Boot 3 / Security 6

Bài tập môn Lập trình Web (WEBPR330479), dựa trên bài giảng `04_JWT` (slide 14 và demo slide 15–34).

> **Giai đoạn 3 (`bai3-quanly-token-db`, đồng bộ sang `main`).** Kế thừa giai đoạn 1 (demo `JWT_springboot3`, đã sửa lỗi slide)
> và giai đoạn 2 (Nimbus), thêm **refresh token, thu hồi token và đăng xuất mọi thiết bị** quản lý trong DB.
>
> | Nhánh | Nội dung |
> |---|---|
> | `bai1-jwt-coban` | JWT cơ bản theo slide (jjwt 0.12.6) |
> | `bai2-jwt-nimbus` | Thay jjwt bằng `nimbus-jose-jwt` |
> | `bai3-quanly-token-db` | Refresh token, thu hồi token lưu trong DB – **nhánh này** |

## 1. Công nghệ & yêu cầu môi trường

| Thành phần | Phiên bản |
|---|---|
| JDK | **21** |
| Spring Boot | 3.5.0 (Spring Security 6.5, Spring Data JPA, Thymeleaf, Validation) |
| JWT | `com.nimbusds:nimbus-jose-jwt` 10.11.1 – HS256 |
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
| `JWT_ISSUER` | Đơn vị phát hành token (claim `iss`), mặc định `vn.iotstar.bt10` |
| `REFRESH_TOKEN_EXPIRATION_TIME` | Hạn refresh token (ms), mặc định `604800000` = 7 ngày |
| `REFRESH_COOKIE_SECURE` | Cờ `Secure` của cookie; mặc định `false` vì chạy HTTP ở localhost, đặt `true` khi dùng HTTPS |
| `DEMO_USER_PASSWORD` | Nếu có, khi khởi động sẽ tự tạo tài khoản demo (nếu chưa tồn tại) |

`.env` đã được chặn trong `.gitignore`.

### 2.2 Khởi tạo database

1. SQL Server phải bật **TCP/IP cổng 1433** (SQL Server Configuration Manager) và cho phép **SQL Server Authentication**.
2. Mở **SSMS** → mở [`database_stage1.sql`](database_stage1.sql) → **F5**. Script tạo DB `BT10`, bảng `users`,
   gán ảnh mặc định cho bản ghi cũ đang có `images = NULL` và thêm tài khoản demo. Chạy lại nhiều lần vẫn an toàn.
3. Mở [`database_stage3.sql`](database_stage3.sql) → **F5**. Script tạo bảng `refresh_tokens` và `revoked_access_tokens`.

| Bảng | Nội dung |
|---|---|
| `users` | Người dùng, mật khẩu băm BCrypt |
| `refresh_tokens` | SHA-256 của refresh token, `family_id` (mỗi lần đăng nhập một family), hạn dùng, `revoked_at`, và `jti` của access token cấp cùng lúc |
| `revoked_access_tokens` | Blacklist access token theo `jti`, giữ tới khi token hết hạn |

Tài khoản demo:

| Họ tên | Email | Mật khẩu |
|---|---|---|
| Nguyễn Hoàng Phương Như | nguyenhoangphuongnhu12@gmail.com | 123456 |

### 2.3 Chạy

```bash
mvn clean test          # 37 test (H2)
mvn spring-boot:run     # chạy với SQL Server thật
```

Mở http://localhost:8005/login → đăng nhập → tự chuyển sang http://localhost:8005/user/profile.

## 3. Danh sách API / chức năng

| Method | URL | Cần token | Mô tả | Kết quả |
|---|---|---|---|---|
| POST | `/auth/signup` | Không | Body `{email, password, fullName}` | 200 user (không có `password`); 400 dữ liệu sai; **409** email trùng |
| POST | `/auth/login` | Không | Body `{email, password}` | 200 `{token, expiresIn}` + cookie `refresh_token`; 401 sai mật khẩu |
| POST | `/auth/refresh` | Không (dùng cookie) | Xoay vòng: cấp access token và refresh token mới | 200 `{token, expiresIn}` + cookie mới; 401 |
| POST | `/auth/logout` | Không (gửi kèm nếu có) | Thu hồi phiên trên thiết bị hiện tại, xóa cookie | 204 |
| POST | `/auth/logout-all` | **Có** | Thu hồi mọi phiên của người dùng trên tất cả thiết bị | 204 / 401 / 403 |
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
| JWT sai định dạng | `InvalidJwtException` (`MALFORMED`) | 401 |
| JWT không dùng HS256 | `InvalidJwtException` (`UNSUPPORTED_ALGORITHM`) | 401 |
| JWT sai chữ ký | `InvalidJwtException` (`INVALID_SIGNATURE`) | 401 |
| JWT hết hạn | `InvalidJwtException` (`EXPIRED`) | 401 |
| JWT sai đơn vị phát hành | `InvalidJwtException` (`INVALID_ISSUER`) | 401 |
| JWT đã bị thu hồi | `InvalidJwtException` (`REVOKED`) | 401 |
| Refresh token thiếu / sai / hết hạn / dùng lại | `InvalidRefreshTokenException` | 401 |
| Tài khoản bị khóa | `AccountStatusException` | 403 |
| Không đủ quyền | `AccessDeniedException` | 403 |
| Email đã tồn tại | `EmailAlreadyExistsException` | 409 |
| Dữ liệu đầu vào sai | `MethodArgumentNotValidException` | 400 |

## 4. Sơ đồ luồng hoạt động

### Đăng nhập và gọi API

```mermaid
sequenceDiagram
    autonumber
    participant B as Trình duyệt (mainjs.js)
    participant F as JwtAuthenticationFilter
    participant C as Controller / TokenService
    participant DB as SQL Server

    B->>C: POST /auth/login {email, password}
    C->>DB: so khớp BCrypt, lưu SHA-256(refresh token)
    C-->>B: 200 {token} + cookie refresh_token (HttpOnly)
    Note over B: access token: localStorage<br/>refresh token: cookie, JavaScript không đọc được

    B->>F: GET /users/me + Bearer access token
    alt không gửi token
        F-->>B: 403
    else verify lỗi (parse → alg → chữ ký → exp → iss)
        F-->>B: 401
    else jti có trong revoked_access_tokens
        F-->>B: 401 đã bị thu hồi
    else hợp lệ
        F->>C: SecurityContext = User
        C-->>B: 200
    end
```

### Tự làm mới và phát hiện token bị đánh cắp

```mermaid
sequenceDiagram
    autonumber
    participant B as Trình duyệt
    participant A as POST /auth/refresh
    participant DB as SQL Server

    B->>A: cookie refresh_token (RT1)
    rect rgb(240, 253, 250)
        Note over A,DB: Transaction 1
        A->>DB: khóa dòng user (UPDLOCK), đọc RT1 theo hash
        alt RT1 còn hiệu lực
            A->>DB: revoked_at(RT1) = now, lưu RT2 cùng family
        else RT1 đã dùng hoặc đã thu hồi
            Note over A: đánh dấu reuse
        end
    end
    alt thành công
        A-->>B: 200 access token mới + cookie RT2
    else reuse
        rect rgb(254, 242, 242)
            Note over A,DB: Transaction 2
            A->>DB: thu hồi cả family + blacklist access token
        end
        A-->>B: 401 + xóa cookie
    end
```

### Vòng đời phiên đăng nhập

```mermaid
stateDiagram-v2
    [*] --> HoatDong: login
    HoatDong --> HoatDong: refresh (xoay vòng)
    HoatDong --> ThuHoi: logout
    HoatDong --> ThuHoi: logout-all
    ThuHoi --> [*]: job dọn dẹp
    HoatDong --> ThuHoi: dùng lại refresh token cũ
    HoatDong --> HetHan: 7 ngày không refresh
    HetHan --> [*]: job dọn dẹp
```

### Quản lý token trong DB

- **Refresh token** là 32 byte (256 bit) từ `SecureRandom`, gửi qua cookie `HttpOnly; SameSite=Strict; Path=/auth`.
  DB chỉ lưu SHA-256, nên lộ DB cũng không lấy được token để dùng.
- **Xoay vòng:** mỗi refresh token chỉ dùng được một lần.
- **Chống race condition:** refresh, logout và logout-all đều khóa dòng user (`PESSIMISTIC_WRITE`) trước khi đọc token. Nhiều request
  dùng chung một refresh token cùng lúc thì chỉ một request thành công.
- **Phát hiện dùng lại:** refresh token đã dùng mà xuất hiện lần nữa nghĩa là có hai bên cùng giữ nó, nên cả family bị thu hồi.
  Việc thu hồi chạy trong transaction riêng và được commit trước khi trả 401, nên lỗi 401 không làm rollback việc thu hồi.
  Transaction này chạy **sau** khi transaction xoay vòng kết thúc, vì lồng vào nhau sẽ tự khóa lẫn nhau.
- **Thu hồi access token:** JWT là stateless nên filter tra `jti` trong blacklist ở mỗi request. Bảng `refresh_tokens` lưu `jti` của
  access token cấp cùng lúc, nhờ đó logout-all thu hồi được cả access token trên thiết bị khác.
- **Phân quyền:** `/auth/logout-all` là `authenticated()` và khai báo **trước** `/auth/**` `permitAll()`, vì Spring Security
  áp dụng rule khớp đầu tiên. Filter chỉ bỏ qua đúng 4 endpoint công khai: signup, login, refresh, logout.
- **Dọn dẹp:** `TokenCleanupJob` (`@Scheduled`, đầu mỗi giờ) xóa các dòng đã hết hạn.
- **Trình duyệt:** `mainjs.js` gặp 401 thì tự gọi `/auth/refresh` rồi gửi lại request. Các lần refresh xếp hàng qua Web Locks nên nhiều
  tab mở cùng lúc không làm kích hoạt nhầm cơ chế phát hiện dùng lại.

### Tạo và verify token bằng Nimbus

**Tạo** (`JwtService.issueToken`): `JWSHeader` (HS256, `typ=JWT`) + `JWTClaimsSet` → `SignedJWT` → ký bằng `MACSigner`.

| Claim | Giá trị |
|---|---|
| `jti` | `UUID` ngẫu nhiên, mỗi token một giá trị, dùng để thu hồi token |
| `iss` | `security.jwt.issuer` |
| `sub` | Email người dùng |
| `iat` / `exp` | Lúc phát hành / sau 1 giờ |

**Verify** (`JwtService.verifyToken`), dừng ở bước đầu tiên bị lỗi:

```mermaid
flowchart LR
    T[Bearer token] --> P{1. Parse được?}
    P -- không --> E1[401 malformed]
    P -- có --> A{2. alg = HS256?}
    A -- không --> E2[401 algorithm]
    A -- có --> S{3. Chữ ký đúng?}
    S -- không --> E3[401 signature]
    S -- có --> X{4. Còn hạn?}
    X -- không --> E4[401 expired]
    X -- có --> I{5. Đúng iss?}
    I -- không --> E5[401 issuer]
    I -- có --> R{jti bị thu hồi?}
    R -- có --> E6[401 revoked]
    R -- không --> OK[Hợp lệ]
```

- `alg` được kiểm tra trước chữ ký để server tự quyết định thuật toán, không tin header do client gửi lên
  (chống đổi thuật toán, `alg=none`).
- `exp` và `iss` chỉ được đọc sau khi chữ ký đúng, vì trước đó payload có thể đã bị sửa.

| | Giai đoạn 1 (jjwt) | Giai đoạn 2 (Nimbus) |
|---|---|---|
| Tạo token | `Jwts.builder()...signWith(key, HS256)` | `new SignedJWT(header, claims)` + `MACSigner` |
| Verify | `parseSignedClaims()` tự kiểm tra chữ ký và `exp` | Tự gọi `MACVerifier`, rồi tự kiểm tra `exp`, `iss` |
| Lỗi | `SignatureException`, `ExpiredJwtException`... | `InvalidJwtException` + `Reason` |
| Claims | `sub`, `iat`, `exp` | thêm `jti`, `iss` |

> Token cấp ở nhánh giai đoạn 1 không có `iss` nên bị từ chối ở nhánh này; trình duyệt sẽ yêu cầu đăng nhập lại.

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

- **`/login`**: giới thiệu cấu trúc JWT và tab Đăng nhập / Đăng ký.
- **`/user/profile`**: thẻ hồ sơ (`GET /users/me`), thẻ access token (đếm ngược, header/payload đã giải mã),
  khu vực **Kiểm thử API** và danh sách người dùng (`GET /users`). Mỗi nút gửi request AJAX thật, kết quả hiện trong
  khung kiểu Postman (sửa được URL, token; xem body và headers):

  | Nút | Request | Kỳ vọng |
  |---|---|---|
  | Thông tin của tôi | `GET /users/me` + Bearer token | 200 |
  | Danh sách người dùng | `GET /users` + Bearer token | 200 |
  | Không gửi token | `GET /users/me` | 403 |
  | Token sai định dạng | `Bearer dfdfdfdfd` | 401 (slide 31 trả 500) |
  | Token sai chữ ký | sửa 5 ký tự cuối signature | 401 |
  | Token bị sửa hạn dùng | payload `exp` lùi 1 giờ, giữ chữ ký cũ | 401 – chữ ký không còn khớp |
  | Làm mới token | `POST /auth/refresh` | 200 |
  | Dùng token đã thu hồi | `POST /auth/logout`, rồi `GET /users/me` bằng token cũ | 401 |
  | Đăng xuất tất cả thiết bị | `POST /auth/logout-all` | 204, phiên kết thúc |

### Rủi ro XSS khi lưu token trong `localStorage`

Mọi đoạn JavaScript chạy trên trang đều đọc được `localStorage`. Nếu trang dính XSS, hoặc một thư viện CDN bị chiếm quyền, kẻ tấn công
lấy được `localStorage.token` và gọi API từ máy của họ.

| | Access token (`localStorage`) | Refresh token (cookie `HttpOnly`) |
|---|---|---|
| JavaScript đọc được | **Có** | Không |
| Nếu bị lộ | Dùng được tối đa 1 giờ | Không lộ qua XSS |
| CSRF | Không (phải tự gắn header) | Chặn bằng `SameSite=Strict` |
| Thu hồi | Blacklist `jti` | `revoked_at` trong DB |

Dự án giảm rủi ro bằng cách:

- access token chỉ sống 1 giờ và thu hồi được khi đăng xuất;
- refresh token sống 7 ngày nằm trong cookie mà JavaScript không đọc được;
- dữ liệu người dùng hiển thị bằng `.text()` thay vì `.html()`; jQuery từ CDN có kiểm tra `integrity` (SRI).

**Rủi ro còn lại:** `HttpOnly` chỉ ngăn *đọc* cookie. Khi XSS đang chạy trong trang, mã độc vẫn có thể gọi `/auth/refresh` ngay trên trình
duyệt nạn nhân để lấy access token mới. Vì vậy chống XSS vẫn là việc chính; ứng dụng thật nên thêm Content-Security-Policy, giữ access token
trong bộ nhớ thay vì `localStorage`, và luôn chạy HTTPS với cookie `Secure`.

## 6. Kịch bản kiểm thử

### 6.1 Test tự động – `mvn clean test`

[`AuthFlowIntegrationTest`](src/test/java/vn/iotstar/AuthFlowIntegrationTest.java) (12 test): signup trả ảnh mặc định
và không lộ mật khẩu; email trùng → 409; dữ liệu sai → 400; sai mật khẩu → 401; token hết hạn sau đúng 1 giờ;
thiếu token → 403; có token → `/users/me`, `/users`, `/users/` trả 200; token sai định dạng / sai chữ ký / hết hạn / sai issuer → 401;
trang view và ảnh tĩnh truy cập công khai.

[`JwtServiceTest`](src/test/java/vn/iotstar/services/JwtServiceTest.java) (11 test): header và claims của token, `jti` không trùng,
từng bước verify và thứ tự giữa các bước, từ chối `alg=none`/HS512, từ chối token thiếu `exp`, secret yếu thì không khởi động.

[`TokenManagementIntegrationTest`](src/test/java/vn/iotstar/TokenManagementIntegrationTest.java) (14 test): thuộc tính cookie, DB chỉ lưu hash,
xoay vòng, dùng lại thì thu hồi cả family mà không ảnh hưởng thiết bị khác, 8 request refresh đồng thời chỉ 1 thành công,
logout, logout-all, job dọn dẹp.

### 6.2 Postman

Import [`postman/BT10_JWT.postman_collection.json`](postman/BT10_JWT.postman_collection.json), chạy **Run collection**
theo thứ tự 01 → 21. Token được tự lưu vào biến của collection.

Ảnh chụp cần chuẩn bị khi nộp:

1. `POST /auth/signup` – 200 (không có trường `password`) và lần 2 – 409.
2. `POST /auth/login` – 200 có `token`, `expiresIn: 3600000`; sai mật khẩu – 401.
3. `GET /users/me` không token – 403; có Bearer token – 200.
4. `GET /users` và `GET /users/` – 200.
5. Token `dfdfdfdfd` – 401 (slide 31 ra 500).
6. Trình duyệt: `/login` (thử sai mật khẩu → thông báo lỗi; tab Đăng ký) → `/user/profile` hiển thị
   thẻ hồ sơ, thẻ access token và bảng `GET /users`; bấm Đăng xuất quay về `/login`.
7. Khu vực Kiểm thử API trên `/user/profile`: chụp khung kết quả của từng nút (200 / 403 / 401).
8. Postman bước 12 → 15: refresh 200, dùng lại refresh token cũ 401, cả family bị thu hồi.
9. DevTools → Network → request `login` → Response Headers: `Set-Cookie` có `HttpOnly`, `SameSite=Strict`, `Path=/auth`.
10. SSMS: bảng `users` (hash BCrypt), `refresh_tokens` (hash SHA-256, `revoked_at`), `revoked_access_tokens`.

## Cấu trúc thư mục

```
vn.iotstar
├── configs       ApplicationConfiguration (B5), SecurityConfiguration (B7), DataInitializer
├── controllers   AuthenticationController (/auth), UserController (/users), ViewController (B10)
├── entity        User (B2), RefreshToken, RevokedAccessToken
├── exceptions    GlobalExceptionHandler (B10), InvalidJwtException, InvalidRefreshTokenException,
│                 EmailAlreadyExistsException
├── filter        JwtAuthenticationFilter (B6)
├── models        LoginUserModel, RegisterUserModel, LoginResponse (B3), AccessToken, TokenPair
├── repository    UserRepository (B4), RefreshTokenRepository, RevokedAccessTokenRepository
└── services      JwtService, AuthenticationService, UserService (B4), TokenService, TokenCleanupJob
resources
├── templates     login.html, profile.html
└── static        css/app.css, js/mainjs.js, images/avatar.svg
```
