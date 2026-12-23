# Coding conventions

Luật cho `backend/`: agent `java-api` đọc trước khi viết code và **dừng, báo PM** khi ticket mâu thuẫn với file này. Nguồn tham khảo đã đối chiếu: `management/decisions/CODING_CONVENTIONS.md` (ADR 0010).

## 1. Cấu trúc và luồng

- Module trước, tầng sau (ADR 0003): `com.shopsphere.<module>.{api, controller, service, repository, domain, dto, mapper}`. Chỉ `api` là công khai giữa các module; `mapper` và các package còn lại là nội bộ (`ModuleBoundaryTest` phải liệt kê cả `mapper`). Hạ tầng dùng chung nằm ở `com.shopsphere.common`.
- Luồng một request: `Controller → Service → Repository / Mapper → Response DTO`. Thành công trả thẳng Response DTO kèm HTTP status; lỗi trả `{ code, message, details }` (xem mục 6).
- Thêm một tài nguyên mới theo thứ tự: entity (+ migration Flyway + cập nhật tài liệu dữ liệu) → repository → Request/Response DTO → mapper → service → controller → `ErrorCode` nếu cần → test.

## 2. Đặt tên

- `PascalCase` class, `camelCase` method/biến, `UPPER_SNAKE_CASE` hằng và `ErrorCode`, package viết thường.
- Hậu tố theo vai trò: `XxxController`, `XxxService`, `XxxRepository`, `XxxRequest`, `XxxResponse`, `XxxMapper`, `XxxValidator`, annotation `@ValidXxx`. Không dùng tiền tố `I` cho interface, không dùng hậu tố `Dto`/`Impl` mặc định.
- Service nội bộ là class cụ thể. **Interface chỉ dùng cho cổng công khai ở package `api`** (để module khác gọi) hoặc khi có từ 2 cài đặt.
- URL tài nguyên dùng danh từ số nhiều (`/users`, `/roles`); tiền tố `/api` do `ApiPrefixConfig` thêm, controller không viết `/api`; chưa đánh phiên bản API.

## 3. Lombok, DTO và entity

- **Bean có dependency (controller, service, component):** `@RequiredArgsConstructor` + `@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)`; trường tự thành `private final`, không viết tay và không `@Autowired`. Trường cần đổi được thì thêm `@NonFinal`. Trường `static` khai báo đầy đủ modifier.
- **DTO là `record` Java** (bất biến, không cần Lombok); thêm `@Builder` khi dựng nhiều trường. Không bao giờ lộ entity ra khỏi service.
- **Entity (ADR 0008):** `@Getter`, `@NoArgsConstructor(access = PROTECTED)`, constructor/`@Builder` cho trường bắt buộc; `@Setter` chỉ ở từng trường được phép đổi. **Cấm `@Data` và `@EqualsAndHashCode` tự động trên entity JPA**; `@ToString` phải loại trường nhạy cảm (`passwordHash`, token) và quan hệ lazy.
- **Entity dùng chung (base):** cột lặp nằm ở lớp cha `@MappedSuperclass` trong `common/persistence` (`BaseEntity` có `id` UUID; `CreatedAtEntity`, `AuditableEntity`, `SoftDeletableEntity`, `SoftDeletableAuditableEntity`). Entity chọn lớp cha khớp cột bảng của mình; **không thêm cột vào bảng chỉ để dùng chung lớp cha** (schema là hợp đồng). Thời gian đặt bằng `@PrePersist`/`@PreUpdate` trong lớp cha.
- **Hằng số dạng tập giá trị cố định dùng enum:** trạng thái, kết quả, loại sự kiện, mã vai trò hệ thống, mã quyền… là `enum`, không dùng `String` hay hằng số rời. Entity ánh xạ bằng `@Enumerated(EnumType.STRING)` (không bao giờ `ORDINAL`); DB giữ cột `varchar` và check constraint khớp enum. Enum cần mã chuỗi ổn định (ví dụ `product:read`) khai báo trường `code` và `getCode()`, không dựa vào `name()`. Ngoại lệ phải ghi lý do trong Javadoc (ví dụ `Role.code` tạo động nên vẫn là chuỗi).

## 4. Controller và service

- **Controller** chỉ nhận request, gọi service, trả kết quả: không nghiệp vụ, không truy cập repository. Body luôn `@Valid @RequestBody`. Chỉ inject service/`api` của module.
- **Service** nhận Request DTO, trả Response DTO, ném lỗi nghiệp vụ bằng `ApiException(ErrorCode.XXX)`. `@Transactional` đặt trên method service (`readOnly = true` khi chỉ đọc), không đặt ở controller hay repository.
- **Phân quyền (ADR 0009, Design v1.0 mục 3.4):** `@PreAuthorize("hasAuthority('order:update')")` đặt trên method service; không hard-code điều kiện vai trò rải rác; không có ngoại lệ "ADMIN vượt mọi kiểm tra". Giao diện ẩn nút không phải bảo mật.
- Dùng `Optional` cho giá trị có thể vắng; không trả `null` cho tập hợp. Không nuốt exception, không `catch (Exception)` rộng.

## 5. Validation và mapper

- Bean Validation (`@NotBlank`, `@Email`, `@Size`…) trên Request DTO; kiểm tại biên, tin bên trong. **`message` của constraint là tên một `ErrorCode`** (ví dụ `@Size(min = 8, message = "PASSWORD_TOO_SHORT")`); `GlobalExceptionHandler` đổi sang thông điệp thật và trả trong `details` (`trường → thông điệp`); không map được thì `VALIDATION_FAILED`. Thêm rule mới = thêm `ErrorCode` cùng tên.
- **Validator tùy biến:** `@ValidXxx` (`@Documented @Target(FIELD) @Retention(RUNTIME) @Constraint(validatedBy = XxxValidator.class)`, có `message()`, `groups()`, `payload()`) + `XxxValidator implements ConstraintValidator<ValidXxx, T>` (tham số đọc ở `initialize()`, logic ở `isValid()`, giá trị `null` hợp lệ để `@NotNull` lo). Mỗi validator có unit test.
- **MapStruct:** `@Mapper(componentModel = "spring")`, tên `toXxx` và `updateXxxFromRequest(..., @MappingTarget ...)`; trường cần xử lý riêng (mật khẩu, vai trò) thì `ignore = true` rồi set trong service. Mapper đặt ở package `mapper` của module.

## 6. Lỗi

- `ErrorCode` là enum trong `common/error`: mã chuỗi `UPPER_SNAKE_CASE` (không đổi giữa các lần phát hành vì frontend dựa vào), `httpStatus`, thông điệp **tiếng Việt**. Không hard-code mã hay thông điệp ở nơi khác.
- Body lỗi: `{ "code", "message", "details" }`; `details` là object, rỗng mặc định, `trường → thông điệp` cho lỗi validation. 401/403 cũng dùng body này.
- Một `@RestControllerAdvice` duy nhất (`GlobalExceptionHandler`) đổi exception thành body lỗi; lỗi bất ngờ ghi log kèm exception và trả `INTERNAL_ERROR`, không lộ nội bộ.

## 7. Cơ sở dữ liệu

- Mọi thay đổi schema là một migration Flyway mới; không `ddl-auto=update`; index mọi khóa ngoại.
- **Identity (ADR 0009, 0013):** thiết kế gốc `management/decisions/ShopSphere_Identity_Access_Database_Design_v1.0.md`. Khóa chính UUID; xóa mềm bằng `deleted_at`: các entity xóa mềm (`User`, `Role`, `Permission`, `UserRole`, `RolePermission`) gắn `@SQLRestriction("deleted_at IS NULL")` làm lớp an toàn mặc định (mọi truy vấn kể cả `findById`/`findAll` bỏ qua bản ghi đã xóa) **và** truy vấn bảo mật (quyền hiệu lực, kiểm ADMIN) vẫn lọc `deleted_at IS NULL` tường minh; xem bản ghi đã xóa chỉ bằng truy vấn native có chủ đích kèm comment lý do; unique có điều kiện `WHERE deleted_at IS NULL`; mã quyền `resource:action`; thời gian `timestamptz`, UTC.
- **Tài liệu mô hình dữ liệu:** mỗi module có file riêng trong `documents/architecture/` (ví dụ `02-identity-data-model.md`). Migration đổi bảng phải cập nhật tài liệu trong cùng thay đổi, kèm dòng "Cập nhật lần cuối". Ticket không đóng khi tài liệu lệch migration.

## 8. Comment, log, cấu hình

- **Comment (ADR 0006):** mỗi class và method viết tay có Javadoc **tiếng Việt, ngắn gọn**, nêu vai trò và lý do (phần Lombok sinh ra không cần). Comment inline chỉ ở chỗ khó (JWT, transaction, validation, kiểm tra quyền). Tên class/method/biến tiếng Anh. Không kể lại lịch sử ticket trong code.
- **Log:** `@Slf4j`; placeholder `{}` thay vì nối chuỗi (`log.info("Tạo user: {}", username)`); `info` cho luồng chính, `warn` cho lỗi nghiệp vụ, `error` kèm exception cho lỗi bất ngờ. **Không log mật khẩu, token, secret, `password_hash`.**
- **Cấu hình:** giá trị nhạy cảm lấy từ biến môi trường trong `application.yml`, không hard-code; cấu hình có cấu trúc bind bằng `@ConfigurationProperties`. Không commit secret.

## 9. Kiểm thử

- Mỗi thay đổi hành vi có test; báo số test. Unit test (JUnit 5 + Mockito) cho service; `@WebMvcTest` cho controller; Testcontainers (Postgres) cho repository và integration. Không merge khi đỏ.
- Test "bị từ chối" do vi phạm constraint DB chạy ở `@SpringBootTest` không transactional có dọn dữ liệu (Postgres abort transaction sau lỗi); test dùng rollback chỉ cho truy vấn đọc.

## 10. Nguyên tắc bảo mật Identity (ADR 0013) — bắt buộc cho mọi lát

1. **Chỉ ADMIN quản lý Role và Permission; không tin dữ liệu Role từ client.** Request DTO không có trường vai trò/quyền; endpoint quản trị nhận **id** và tra lại trong DB (chưa xóa, `is_assignable`). Quyền chỉ-ADMIN (`PermissionCode.isAdminOnly()`: `role:manage`, `permission:manage`, và quyền gán vai trò cho user sau này) không được gán cho role khác `ADMIN`. Mọi thao tác quản trị **đọc lại actor từ DB** (còn hoạt động, chưa xóa mềm, vẫn có quyền), không chỉ tin token.
2. **Không mất ADMIN cuối cùng:** kiểm tra trong transaction dưới `pg_advisory_xact_lock` dùng chung rồi mới ghi, cho thu hồi vai trò ADMIN, vô hiệu hóa, khóa, xóa mềm tài khoản ADMIN. Cấm thu hồi quyền khỏi role `ADMIN`, cấm xóa mềm hay đổi mã role `ADMIN`; ADMIN không tự thu hồi ADMIN của chính mình.
3. **JWT gọn:** access token 15 phút chỉ có `sub` (userId), `jti`, `iat`, `exp`, `roles`, `perms`; refresh token là chuỗi ngẫu nhiên, chỉ lưu bản băm SHA-256 trong `refresh_tokens`, xoay vòng mỗi lần dùng, dùng lại token đã thay thế = thu hồi cả chuỗi (`family_id`). Làm mới token nạp lại quyền và kiểm tài khoản từ DB. Đổi vai trò/quyền, vô hiệu hóa, khóa, xóa mềm, đổi mật khẩu **thu hồi refresh token** của người bị ảnh hưởng. Độ trễ tối đa của access token đã phát hành là 15 phút.
4. **User không tự đổi Role:** `PUT /me` dùng DTO riêng không có vai trò, tách khỏi nhóm endpoint quản trị (`/admin/...`).
5. **Soft delete nhất quán:** xem mục 7; bản ghi đã xóa không bao giờ ra khỏi truy vấn thông thường.
6. **Audit mọi thao tác bảo mật quan trọng:** ghi `user_security_events` cùng transaction với hành động; riêng `LOGIN_FAILED` và `ACCESS_DENIED` ghi bằng transaction độc lập (`REQUIRES_NEW`); ghi cả thất bại; không ghi mật khẩu, hash, token, secret.

## 11. Hợp đồng

REST response shapes (DTO), mã lỗi, mã trạng thái, quyền và schema DB là **hợp đồng**: đổi chúng là quyết định của PM/Owner, không phải sửa cục bộ.
