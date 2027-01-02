# Candidate decisions

Decisions that are *on the table* but not yet made. When one is resolved, promote it to a numbered ADR (`NNNN-slug.md`) and add it to the [index](README.md); when one is dropped, delete it with a one-line note in the relevant ticket.

Keep entries short — a candidate is a question, not a spec.

## Open questions

- *(example)* **When do we graduate from the file board to a shared database?** Trigger: a second (especially non-technical) teammate, or parallel agents colliding on `STATUS.md`. See pm-playbook → "Graduate to a team board". → *resolve to an ADR when the trigger fires.*

- **Đổi frontend 0023 theo RBAC chuẩn (thay đổi hợp đồng).** Từ "chỉnh quyền từng nhân viên" sang "đổi vai trò nhân viên + quản lý vai trò". Trigger: khi mở ticket nối frontend với backend thật. Xem ADR 0007.
- *(Đã chốt 2026-12-22, ADR 0012: tạo ADMIN đầu tiên bằng command bootstrap theo `ShopSphere_Bootstrap_ADMIN_Design_v1.0.md`.)*
- **Thiết kế break-glass** (khôi phục khi mất hết ADMIN): phải có và được thử trước khi lên production (ADR 0012, điểm 8).
- **Có thêm quyền `user:manage_roles` không?** Quyết ở lát quản trị người dùng; thêm bằng migration `V3` (ADR 0012, điểm 7).
- **Bắt buộc đổi mật khẩu lần đầu cho ADMIN bootstrap?** Cần cột hoặc cờ mới nếu có; quyết khi làm lát đổi mật khẩu (ADR 0012, điểm 6).
- **Xác nhận chính sách tái sử dụng username/email sau soft delete** (ADR 0009, điểm 2): đang áp dụng mặc định "cho phép tái dùng" theo partial unique index; Owner xác nhận khi làm lát đăng ký. (Ngưỡng khóa tài khoản đã chốt: 5 lần / 15 phút, ADR 0009.)
- *(Đã chốt 2026-12-22, ADR 0011: hồ sơ khách ở lại `users`, username do người dùng nhập, thêm `REGISTERED`.)*
- *(Đã chốt 2026-12-23, ADR 0014: `management/` nằm cùng repo sản phẩm công khai.)*
- *(Chốt 2026-12-23, ADR 0015: không tái dùng username/email; `/api/v1`; dạng bao response; hợp đồng đăng ký.)*
- **Giới hạn tần suất, xác thực email, CAPTCHA cho đăng ký** chưa làm; việc báo "username/email đã dùng" cho phép dò tài khoản (ADR 0015, điểm 19). Cần quyết trước khi lên production.
- **Frontend phải theo dạng bao và `/api/v1`** khi nối backend thật (mock hiện chưa đổi); form đăng ký cần thêm ô username.
- **Thu hẹp content negotiation chỉ cho `/api/**`** (F8, ticket 0027): hiện `ignoreAcceptHeader` áp cho cả `/actuator/health`; làm khi có client cần `Accept` vendor của actuator (ví dụ Spring Boot Admin). Cùng nhóm: lỗi phẳng do container trả (`TRACE`, CORS origin lạ, header quá dài) và ArchUnit chưa bắt `@Query("delete ...")` trên `User`.
- *(Chốt 2026-12-23, ADR 0018: log bằng Log4j2; mã tương quan `requestId` và `X-Client-Message-Id`; tắt `SqlExceptionHelper` để không lộ username/email khi hai request tranh nhau — ticket 0030.)*
- **Log tập trung, xoay vòng file, định dạng JSON cho production, tracing phân tán:** thuộc hạ tầng (`ops`), chưa làm (ADR 0018).
- **Frontend phải sinh `X-Client-Message-Id` cho mọi lần gọi `/api/**`** theo `<username|anonymous>-<yyyyMMddHHmmssSSS UTC>` khi nối backend thật (ADR 0018); thiếu thì 400. Cần ticket frontend khi bắt đầu nối.
- **Kiểm soát quyền truy cập và thời gian lưu log ELK** vì log có `username` (ADR 0018); việc của `ops`.

## Việc làm sau khi hoàn thành module identity (Owner chốt 2026-12-23: ghi lại, quay lại làm sau)

Chưa mở ticket; mở khi identity xong. Các mục trùng với danh sách trên được gộp lại ở đây để dễ rà.

**Đăng ký và nhận diện người dùng**
- Giới hạn tần suất (rate limiting) cho đăng ký.
- Xác thực email.
- CAPTCHA.
- Việc báo "username/email đã dùng" (409) cho phép dò tài khoản tồn tại (ADR 0015); cân nhắc cùng rate limiting.
- Ký tự trông trống không bị chặn ở `fullName` (U+3164, U+2800).
- Hibernate ghi `ERROR ... Detail: Key (...)` kèm giá trị username/email khi hai request tranh nhau (đã tắt `SqlExceptionHelper`, cần kiểm lại ở các luồng khác).

**Log và mã tương quan (ADR 0018)**
- Sửa lời tài liệu: `clientMessageId` là mã của một thao tác/use case, client dùng lại cho các request cùng thao tác (Owner xác nhận cách hiểu 2026-12-23; chưa sửa ADR 0018 và hợp đồng API).
- QA-10 (P3): log truy cập ghi 400 nhưng client nhận 401 với đường dẫn bị tường lửa Spring Security từ chối (`;`, `%0d%0a`).
- G-1: thiếu test chặn echo giá trị sai vào header phản hồi 400. D-1: sửa lời TC-18 (không bắt buộc stack trace ở đường role CUSTOMER bị xóa mềm). J-1: ~13 hàm test hỗ trợ thiếu Javadoc.
- Thêm `userId` vào MDC từ token khi làm login, để lọc log đáng tin (tiền tố username không được tin).
- Log JSON/tách trường cho ELK, xoay vòng file, kiểm soát truy cập và thời hạn lưu log (có `username`), tracing xuyên dịch vụ: giao `ops`.
- Quy tắc truyền MDC khi thêm `@Async`/executor (đã ghi trong `coding-conventions.md`).

**API và bảo mật chung**
- Thu hẹp content negotiation chỉ cho `/api/**` (F8).
- Phản hồi lỗi ngoài dạng bao: header không có dấu `:`, `User-Agent` quá dài, lỗi do container. Phản hồi 400 của bộ lọc chưa có header bảo mật của Spring.
- ArchUnit chưa bắt được `@Query("delete ...")` trên `User`.
- IP sự kiện dùng `getRemoteAddr()`; sau reverse proxy cần cấu hình `forward-headers-strategy` trước khi tin `X-Forwarded-For`.
- Lỗ test không-flaky: nguyên nhân gốc lỗi "Proxy 403" của `AcceptHeaderRealHttpTest` (ticket 0029) chưa chứng minh; theo dõi nếu tái hiện.

**Slice identity còn lại (theo thứ tự đề xuất)**
2b bootstrap ADMIN (ADR 0012) · 3 login (JWT 15 phút, refresh token, khóa 15 phút sau 5 lần sai; đổi `JWT_EXPIRATION_MINUTES` 60→15 trong `.env.example` và `application.yml`) · 4 xác thực request và `@PreAuthorize` · 5 `GET/PUT /me` · 6 refresh và logout · 7 đổi mật khẩu · 8 quản trị người dùng (khóa advisory dùng chung, bảo vệ ADMIN cuối, có thể thêm `user:manage_roles`) · 9 quản trị vai trò và quyền · 10 xem nhật ký bảo mật.

**Khác**
- Frontend chưa nối với backend đăng ký thật: thêm ô username vào form đăng ký, gửi header `X-Client-Message-Id` ở mọi lần gọi `/api/**`, đọc dạng bao và `/api/v1`, ánh xạ lại mô hình quyền của ticket 0023 sang RBAC (xem mục trên).
- Break-glass khi mất hết ADMIN, `must_change_password` cho ADMIN bootstrap (đã có ở danh sách trên).
- `package-info.java` vẫn viết bằng tiếng Anh (ADR 0006 yêu cầu tiếng Việt).
- Xóa `decisions/Register.md` (Owner xóa).

- **Rate limiting cho login và đăng ký (ticket riêng, Owner chốt 2026-12-24 làm sau ticket 0031):** theo IP và theo identifier, độc lập với khóa tài khoản, `429 TOO_MANY_REQUESTS` + `Retry-After` (mã lỗi đã khai báo ở ticket 0031); bộ nhớ trong trước, Redis khi có nhiều máy chủ. Thiếu nó thì kẻ tấn công vẫn có thể cố tình khóa tài khoản người khác.
- **Danh sách proxy tin cậy cho `X-Forwarded-For`** khi có Nginx (`ops`); trước đó IP ghi nhận là `getRemoteAddr()` (ADR 0019 điểm 16).
- **Chuẩn hóa Unicode cho username/email so sánh không phân biệt hoa/thường (F-3, ticket 0031):** `lower()` của Postgres làm `ALİCE` (U+0130) và `Kate` (K Kelvin U+212A) đăng nhập được thành `alice`/`kate`; username đăng ký chỉ nhận ASCII nên không bị đụng khi đăng ký, nhưng khi đăng nhập identifier không bị giới hạn ASCII. Vẫn cần đúng mật khẩu và dùng chung bộ đếm khóa nên rủi ro thấp. Cách xử lý có thể: chỉ chấp nhận identifier ASCII hoặc chuẩn hóa Unicode trước khi tìm.
- **Log truy cập cuối request không có `userId` (F-5)** và **DB sập mất ~30 giây mới ra 503 (F-7):** chấp nhận ở ticket 0031; xem lại khi làm lát 4 (xác thực request) và khi cấu hình timeout kết nối.
- **Đánh số lại rate limiting từ TC-55** khi mở ticket riêng cho nó.

## Ghi lại từ ticket 0032 (logout, ADR 0020; Owner chốt 2026-12-25: làm sau)
- **Rate limiting gộp cho đăng ký, đăng nhập, đăng xuất** (design-logout mục 8.7: theo IP và user): làm một ticket chung; `TOO_MANY_REQUESTS` đã khai báo.
- **Thu hồi access token ngay** (denylist `jti` / token version / tra phiên mỗi request): MVP chấp nhận token sống tối đa 15 phút sau logout.
- **Kiểm thử đồng thời refresh và logout** (LOGOUT-15/16) khi làm API refresh (lát 6b); cần khóa dòng hoặc cập nhật có điều kiện.
- **Frontend đăng xuất:** gọi `POST /auth/logout` với `credentials: include`, xóa access token và trạng thái đăng nhập, về trang đăng nhập.
- **Kiểm tra `Origin`** cho request từ trình duyệt; `Secure`/`SameSite` theo kiến trúc triển khai thật.
- **Logout một thiết bị và danh sách thiết bị** (ngoài phạm vi design v1.0).

## Ghi lại từ ticket 0033 (`/auth/me`, ADR 0021; Owner chốt 2026-12-25: làm sau)
- **Frontend:** API client gửi Bearer và `X-Client-Message-Id`, hiển thị user và vai trò, xử lý 401 (refresh hoặc về đăng nhập) và 403 `ACCOUNT_NOT_ACTIVE` (xóa trạng thái, báo tài khoản không hoạt động).
- **Rate limiting 429 cho `/me`:** gộp vào ticket rate limiting chung.
- **Nhất quán vai trò:** JWT giữ vai trò cũ tối đa 15 phút sau khi ADMIN đổi; cần chiến lược riêng cho API nhạy cảm (cùng chủ đề thu hồi access token ngay).- **QA-01 (thấp): ánh xạ 503 chưa đủ** trong `AuthLoginService`, `AuthLogoutService`, `AuthCurrentUserService`: sau khi DB khởi động lại, kết nối cũ trong pool gây `JpaSystemException` (SQLState 57P01) → request đầu ra 500 thay vì 503. Nên một ticket mở rộng ánh xạ chung (SQLState 57P01, 08xxx).
- **Log 403 `ACCOUNT_NOT_ACTIVE` không có `userId`** vì controller dọn MDC trước khi `GlobalExceptionHandler` ghi log (chỉ ảnh hưởng truy vết).
- **Phương thức sai trên `/auth/me`** ra 401 (`denyAll`) thay vì 405; chấp nhận được.

## Ghi lại từ ticket 0034 (đổi mật khẩu, ADR 0022; Owner chốt 2026-12-25: làm sau)
- **Rate limiting 429 theo User ID và IP cho đổi mật khẩu** (gộp ticket rate limiting chung với register/login/logout/`/me`). **Rủi ro đến khi làm:** người giữ access token bị đánh cắp dò mật khẩu hiện tại không giới hạn số lần (thiết kế không khóa tài khoản theo mật khẩu hiện tại sai).
- **Frontend đổi mật khẩu:** form, API client, `INVALID_CURRENT_PASSWORD` (401) phải phân biệt với 401 token để không kích hoạt refresh/đăng xuất; 403 xóa trạng thái; 429 không tự gửi lại; thành công thì xóa access token và về trang đăng nhập.
- **Kiểm thử Refresh vs Change Password** (design mục 9.2) khi làm API refresh (lát 6b).
- **Ánh xạ 503 sau khi DB dừng đột ngột** (QA-01 của 0033, CP-23 của 0034): `JpaSystemException` "Unable to rollback" không được ánh xạ; chung cho login, logout, `/me`, đổi mật khẩu → mở một ticket sửa chung (SQLState 57P01, 08xxx).
- **Khóa do đăng nhập sai để status LOCKED đến lần đăng nhập kế tiếp** (mở khóa lười, chỉ ở login): user hết hạn khóa vẫn bị 403 ở `/me` và đổi mật khẩu cho tới khi đăng nhập lại; cân nhắc khi làm lát 4 (`@PreAuthorize`).

## Ghi lại từ ticket 0038 (danh sách user `GET /api/v1/users`, ADR 0024; Owner chốt 2026-12-28: làm sau)
- **Chỉ mục hiệu năng cho danh sách user:** tìm `keyword` dạng `lower(col) like '%kw%'` không dùng được chỉ mục B-tree hiện có; chưa có chỉ mục `(created_at desc, id desc)` cho sắp xếp cố định. Bảng nhỏ không sao; khi dữ liệu lớn mở một ticket thêm `pg_trgm` (GIN) và chỉ mục sắp xếp (cần migration, Owner duyệt).
- **Ánh xạ 503 sau khi DB dừng đột ngột** (QA-03 của 0038): lỗi `500` thay vì `503` khi truy vấn bị ngắt giữa chừng (SQLSTATE 57P01); chấp nhận như 0033, gộp vào ticket sửa chung ở mục 0033/0034.
- **`400 CLIENT_MESSAGE_ID_INVALID` không có `Cache-Control`** (QA-02, kế thừa từ `CorrelationFilter`).
- **Rate limiting 429 cho `GET /users`:** gộp vào ticket 0036.
- **Đăng nhập thật qua CAPTCHA chưa thử qua HTTP** trong QA 0038 (token tự ký bằng khóa dev); chỉ có test tích hợp của `java-api` phủ.

## Ghi lại từ ticket 0039 (chi tiết user `GET /users/{id}`, ADR 0025; làm sau)
- **Ánh xạ 503 khi DB dừng thật** (QA F-1, P2, kế thừa như 0033/0034/0038): request đầu lấy kết nối cũ trong pool ra `500` (`JpaSystemException` "Unable to rollback"), các request sau `503` sau 30 giây (Hikari `connectionTimeout`). Ticket sửa chung: ánh xạ `JpaSystemException`/`TransactionException` do mất kết nối (SQLSTATE 57P01, 08xxx) sang 503 và rút ngắn timeout. Case UD-26/UL-32 nên thêm bước dừng DB thật.
- **Log truy cập ghi đường dẫn thô** (`CorrelationFilter`): `id` sai hiện trong dòng `GET /api/v1/users/<id> -> 400`. QA đánh giá không phải rò rỉ (không thể giả mạo dòng log, bị cắt khi quá dài, không ghi query/token/email); cân nhắc che đường dẫn nếu sau này có `id` nhạy cảm.
- **Đường dẫn lạ ra 401 thay vì 400/405:** `;x=1`, `%0A`, `%252d`, dấu `/` cuối, và method sai trên `/users/{id}` ra `401 UNAUTHORIZED` (qua `/error` + `denyAll`); `%00`, `%2F` ra HTML 400 của Tomcat. Không lộ dữ liệu. `/api/v1/users/` (đoạn rỗng) nay là 404 cho ADMIN.
- **Test pin thứ tự `roles`** (QA M10): chưa test nào khóa thứ tự; rủi ro thấp.
- **Test `Allow` kiểm mọi giá trị** (QA F-9, P3, ticket 0039): test hiện chỉ đọc giá trị đầu của header `Allow`; dùng `getHeaders("Allow")`. `Allow` của 405 là `GET`, của OPTIONS là `GET,HEAD,OPTIONS` (vô hại).

## Ghi lại từ ticket 0040 (cập nhật user `PATCH /users/{id}`, ADR 0026; làm sau)
- **Đồng nhất quy tắc username giữa PATCH và đăng ký** (QA F1, cần Owner quyết): PATCH theo regex design nên nhận `admin`, `root`, `system`, `support`, `Administrator`, `_abc`, `____`, `....` mà đăng ký từ chối; nguy cơ mạo danh/chiếm tên. Đề xuất dùng chung một bộ quy tắc (tên dành riêng + ký tự đầu/cuối).
- **Rate limiting 429 cho `PATCH /users/{id}`** (QA F2): một token khóa/vô hiệu hàng trăm tài khoản không bị giới hạn; token ADMIN đã bị vô hiệu vẫn dùng được tới `exp` (tối đa 15 phút). Gộp vào 0036; cân nhắc thêm thu hồi access token ngay cho API nhạy cảm.
- **Đường dẫn lạ ra 401** (QA F3, kế thừa 0039): `/users/{id}/`, `/users/{id}/roles`, `;x=1`, `//users` ra `401 UNAUTHORIZED` kể cả với token ADMIN hợp lệ.
- **503 khi DB dừng/tạm dừng** (QA F4): `docker stop` ra 500 (chấp nhận, ADR 0026 điểm 12); `docker pause` có request treo hơn 60 giây (Hikari timeout); gộp vào ticket sửa chung ánh xạ 503 + rút ngắn timeout.
- **Khóa tay khi đăng nhập trả 401 chung, không 423** (QA F5): chủ ý (ADR 0019 chỉ lộ 423 cho khóa có hạn); xem lại nếu frontend cần thông báo "tài khoản bị khóa".
- **Chưa có `/auth/refresh`**: thu hồi refresh token mới kiểm được ở DB; thêm test hồi quy khi làm API refresh (lát 6b).
- **Thứ tự khóa bắt buộc cho API gỡ vai trò ADMIN / xóa mềm user sau này:** khóa dòng user đích trước, advisory lock sau, dùng chung `LastAdminGuard` (coding-conventions mục 10F).
- **Brief `qa` cho ticket backend:** thêm fault injection bằng trigger Postgres để chứng minh rollback; kiểm khung đua bằng mutant bỏ khóa; đăng nhập thật cần đọc ảnh CAPTCHA (dùng Read), script không giải được.

## Ghi lại từ ticket 0041 (`PATCH /users/{id}` v2.0, ADR 0027; làm sau)
- **`revokedSessions` đếm token hay family:** hiện đếm token (hàng). Khi làm `/auth/refresh` (lát 6b) giữ bất biến mỗi family đúng 1 token ACTIVE; nếu thiết kế cho phép nhiều token ACTIVE trong một family thì Owner phải chốt lại "session" là family hay token.
- **Ca đua mất cập nhật (lost update)** (`qa-evidence/lost.py` của 0041) nên vào bộ ca chuẩn cho mọi API ghi: mutant bỏ khóa dòng chỉ bị bắt bằng ca này. So `Allow` theo tập, không theo chuỗi, trong test case.
- **415 đến trước `INVALID_UUID`/404/self** với người có `user:update` (Content-Type khác JSON); ADR không nêu, giữ như 0040.
- **Khi `docker stop` DB, PATCH trả 503 sau ~30 giây** (tốt hơn 500 đã chấp nhận); `docker pause` treo > 60 giây (timeout Hikari). Gộp vào ticket sửa chung ánh xạ 503 + rút ngắn timeout.
- **Body sai + user vừa bị xóa mềm giữa hai bước** có thể ra `400` thay vì `404` (khe hở chỉ ở thứ tự lỗi, không ảnh hưởng dữ liệu).

## Ghi lại từ ticket 0042 (`DELETE /users/{id}` + V5, ADR 0028; làm sau)
- **Thông điệp `LAST_ACTIVE_ADMIN_PROTECTED`** vẫn nói "khóa hoặc vô hiệu hóa" khi xóa; mã và 409 đúng, chỉ câu chữ gây hiểu nhầm. Ticket nhỏ làm thông điệp trung tính.
- **Access token cũ của user đã xóa** còn dùng được tới `exp` (tối đa 15 phút); `/auth/me` trả 403 `ACCOUNT_NOT_ACTIVE`. ADMIN có token cấp trước V5 bị 403 tới khi đăng nhập lại.
- **Mutant sống tương đương:** bỏ `FOR UPDATE` (D16) không bị test hộp đen bắt vì khóa advisory vẫn bảo vệ bất biến; giữ khóa. Mutant bỏ self-check ở writer, bỏ `@PreAuthorize`, bỏ `no-store` ở controller đều có lớp khác che.
- **UUID dạng `{...}`** bị Tomcat trả 400 HTML trước ứng dụng (GET/PATCH/DELETE giống nhau); gộp vào ticket chung nếu muốn envelope.
- **Chưa kiểm:** 503 khi DB dừng (chấp nhận 500), tái dùng refresh token cũ (chưa có `/auth/refresh`), 429 (ticket 0036).
- **Brief `qa`:** không đặt ca lỗi nền đã biết (XD-19 brace) trong bộ test chạy mutant; helper `delete()` dùng `tok=""` cho "không token"; `pgrep -f` trong vòng until tự khớp chính nó.

## Ghi lại từ ticket 0043 (`GET /roles`, ADR 0029; làm sau)
- **Test flaky có sẵn:** `UserDetailSecurityTest.malformedIdIs400WithoutEcho` kiểm id `"123"` không có trong body, nhưng `timestamp` có thể chứa `.123Z` (gặp 1/3 lần chạy). Sửa test (kiểm đúng trường message) bằng ticket/bug nhỏ.
- **Seed `ADMIN.is_assignable=true`** lệch ví dụ design (`false`); xem lại khi làm API gán role.
- **`role:read` chưa thuộc tập chỉ-ADMIN** của `PermissionCode`; cân nhắc khi làm quản lý permission của role.
- **QA 0043:** `/api/v1/roles/{id}` và đường con vẫn `denyAll` (401 cả với ADMIN); API chi tiết role phải mở matcher. Timestamp tròn giây không có phần lẻ (`...00Z`), frontend parse ISO-8601 tổng quát. `HEAD` trả 200 với ADMIN. `400 CLIENT_MESSAGE_ID_INVALID` không có `no-store` (như 0042). Token ADMIN trước V6 bị 403 tới khi đăng nhập lại: ghi vào ghi chú nâng cấp cho frontend/ops.
- **Brief BA/qa:** với API chỉ-permission, thêm ca chuẩn "có permission nhưng không có role ADMIN" (và ngược lại) vào `test-cases.md`; tái dùng bộ script hồi quy `q.py`, `run1.py`, `run5.py` của 0042.

## Ghi lại từ ticket 0044 (`POST /roles`, ADR 0030; làm sau)
- **Thông điệp `INVALID_REQUEST`** (từ 0040) còn nhắc "ít nhất một trường cần cập nhật", lệch với tạo role; đổi sang thông điệp trung tính là đổi hợp đồng chung, gộp với việc sửa thông điệp `LAST_ACTIVE_ADMIN_PROTECTED`.
- **`PUT/PATCH/DELETE /roles`** cần `role:read` mới ra 405 (token chỉ có `role:manage` ra 403); không ảnh hưởng ADMIN.
- **Thiếu `Content-Type: application/json`** ra 415 hoặc 400 (như `PATCH /users`).
- **`code` kiểm trên giá trị gốc rồi mới UPPERCASE** để ký tự Unicode (`ß`, `ı`) không thành ASCII hợp lệ.
- **QA 0044:** ký tự NUL/điều khiển có thể gây 500 ở các API ghi khác (`PATCH /users` username/email/…), chưa kiểm; kiểm bằng ca chuẩn "NUL/C0/DEL" cho mọi trường chuỗi tự do. C1 (U+0080..9F) vẫn được nhận. Bộ hồi quy 0043 bản gốc (`run1/run2`) lỗi thời sau ADR 0030, dùng bản cập nhật trong `docs/backlog-0044-identity-create-role/qa-evidence/regression/`.

## Ghi lại từ ticket 0045 (`PATCH /roles/{id}`, ADR 0031; làm sau)
- **API xóa mềm role sau này phải tăng `version`**, nếu không một PATCH đang chạy có thể cập nhật dòng vừa bị xóa mềm (ghi ở conventions 10H).
- **`ROLE_UPDATE_CONFLICT`** dùng thông điệp tiếng Việt, khác ví dụ tiếng Anh trong design 6.1.
- **`strip()` của Java cắt cả U+001C–U+001F ở hai đầu** (bị bỏ chứ không 400; giữa chuỗi vẫn chặn), giống 0044.
- **Version trong request (`If-Match`)**: hiện khóa lạc quan chỉ bảo vệ hai request chồng nhau; thêm version từ client nếu cần chống ghi từ trạng thái cũ.
- **File design `design-update-role.md` bị cắt cuối mục 11**; nhờ Owner bổ sung nếu có tiêu chí còn thiếu.

## Ghi lại từ ticket 0046 (`DELETE /roles/{id}`, ADR 0032; làm sau)
- **Ràng buộc cho ticket API gán/thu hồi role cho user:** phải khóa role bằng cùng `PESSIMISTIC_WRITE` (`SELECT … FOR UPDATE`) và kiểm `deleted_at IS NULL` + `is_assignable = true` trong transaction trước khi tạo `user_roles`; nếu không, đua với DELETE có thể để lại liên kết active trỏ role đã xóa. Giao thức ghi ở `coding-conventions.md` mục 10I; test đua 0046 (XRD-24) mới dùng bản mô phỏng.
- **Thông điệp `INVALID_REQUEST`** dùng chung từ 0040 vẫn nói "có ít nhất một trường cần cập nhật", không hợp với DELETE có body; đổi là quyết định hợp đồng chung (0040–0046).
- **`lock_timeout` 3 giây** đang là hằng số trong `RoleDeleteWriter`; cân nhắc cấu hình được khi có nhu cầu.
- **Role đã gán cho user chưa có cách gỡ bằng API** tới khi có API thu hồi role; tới lúc đó chỉ gỡ được qua DB (ADR 0032).
