# ADR 0010: Đối chiếu bộ quy ước code tham khảo với backend ShopSphere

**Status:** Accepted — một phần được thay bởi [ADR 0015](0015-register-api-contract-and-api-conventions.md) (dạng bao `ApiResponse` và tiền tố `/api/v1`) và [ADR 0016](0016-base-controller.md) (có `BaseController`) và [ADR 0018](0018-logging-log4j2-and-request-correlation.md) (log dùng Log4j2 với `@Log4j2`)
**Date:** 2026-12-22
**Owner:** <the Owner>

## Context

Owner cung cấp [`CODING_CONVENTIONS.md`](CODING_CONVENTIONS.md), mô tả phong cách code của dự án `hello-spring-boot` (xếp package theo tầng, `ApiResponse<T>` + `BaseController`, interface `IXxxService`, MapStruct, Log4j2…), và yêu cầu lấy hoặc bỏ cho hợp với ShopSphere. Một số điểm xung đột với quyết định đã chốt: ADR 0003 (module theo bounded context), ADR 0008/0009 (Lombok, entity, xóa mềm), và hợp đồng lỗi `{ code, message, details }` của skeleton (ticket 0001).

## Decision

Bản áp dụng nằm ở `backend/documents/coding-conventions.md` (luật của agent `java-api`). File tham khảo giữ nguyên, không phải luật.

**Lấy nguyên hoặc gần nguyên**
- `@RequiredArgsConstructor` + `@FieldDefaults(level = PRIVATE, makeFinal = true)` cho controller, service và mọi bean có dependency; không `@Autowired`; `@NonFinal` khi cần trường đổi được.
- Controller không chứa nghiệp vụ; `@Valid @RequestBody`; URL tài nguyên số nhiều; controller chỉ gọi service.
- Service nhận Request, trả Response, không lộ entity; `@PreAuthorize` đặt trên method service (cũng là ví dụ ở mục 3.4 của Design v1.0 — thay cho câu "ở controller" cũ trong `01-overview.md`).
- Mã lỗi là enum `ErrorCode` (mã chuỗi, `httpStatus`, thông điệp tiếng Việt); `ApiException` nhận `ErrorCode`; `message` của constraint validation là **tên `ErrorCode`**, handler đổi sang thông điệp thật; annotation validate tùy biến là `@ValidXxx` + `XxxValidator` (`null` hợp lệ, có test).
- MapStruct (`componentModel = "spring"`, `toXxx`, `updateXxxFromRequest`), thêm khi chức năng đầu tiên cần.
- Logging: `@Slf4j`, placeholder `{}`, mức log theo loại, **không log mật khẩu/token/secret**.
- Cấu hình nhạy cảm qua biến môi trường, cấu trúc qua `@ConfigurationProperties`.
- Đặt tên `Request`/`Response`, `Mapper`, `Repository`, `Validator`, `@ValidXxx`; checklist thêm tài nguyên mới (có chỉnh cho module).

**Bỏ hoặc không áp dụng**
- **`ApiResponse<T>` + `Result` + `BaseController`:** HTTP status đã nói thành công hay thất bại; lỗi đã có hợp đồng `{ code, message, details }` với mã chuỗi (frontend mock đang dùng `FORBIDDEN`, `LAST_ADMIN`…); bọc thêm một lớp làm đổi mọi response và dùng mã số thay mã chuỗi. Thành công trả thẳng Response DTO.
- **Interface `IXxxService` + `XxxServiceImpl` cho mọi service:** tiền tố `I` không theo thông lệ Java và thêm file không có lợi khi chỉ có một cài đặt. Service nội bộ là class cụ thể; **interface chỉ dùng cho cổng công khai ở package `api`** của module (ADR 0003) hoặc khi có từ 2 cài đặt.
- **Cấu trúc package theo tầng:** giữ module-trước-tầng của ADR 0003 (`com.shopsphere.<module>.{api,controller,service,repository,domain,dto,mapper}`).
- **Entity dùng `@Data`/`@Builder`/`@AllArgsConstructor`, id `String`, `AuditingEntityListener`, `@ManyToMany Set<>`:** trái ADR 0008 (cấm `@Data`), UUID kiểu `UUID`, lớp base `@PrePersist` (ADR 0009 và ticket 0024) và bảng nối có xóa mềm.
- **`/api/v1`:** chưa cần đánh phiên bản API; giữ tiền tố `/api`.
- **Log4j2:** dùng Logback mặc định của Spring Boot qua SLF4J; `@Slf4j` chạy với cả hai.
- **Mục 14 của file tham khảo** (điểm chưa nhất quán của `hello-spring-boot`) không áp dụng cho ShopSphere.

**Làm rõ ADR 0008:** DTO mặc định là `record` Java (bất biến, không cần Lombok); Lombok dành cho entity và class có dependency.

## Alternatives considered

- **Áp dụng nguyên bộ quy ước tham khảo:** nhất quán với dự án cũ nhưng phá hợp đồng lỗi, ADR 0003 và ADR 0008, nên phải đổi nhiều thứ đã build và đã qua QA.
- **Bỏ hết, giữ quy ước cũ:** bỏ lỡ những phần tốt (enum `ErrorCode`, mapper, validator, `@FieldDefaults`) phù hợp với mục tiêu code sạch, dễ học.

## Consequences

- Lát đầu tiên có API (đăng ký) phải: thêm enum `ErrorCode` và cho `ApiException`/`GlobalExceptionHandler` dùng nó (đổi thông điệp tiếng Anh cũ của skeleton sang tiếng Việt; mã chuỗi giữ nguyên); thêm MapStruct (cấu hình cùng Lombok, cần `lombok-mapstruct-binding`); thêm package `mapper` vào danh sách phần nội bộ của `ModuleBoundaryTest`.
- Quy ước "kiểm tra quyền ở service" đổi câu tương ứng trong `01-overview.md`; cần canh để method được gọi từ ngoài bean (qua proxy) mới được kiểm.
- Frontend không đổi hợp đồng: thành công vẫn là dữ liệu thuần, lỗi vẫn `{ code, message, details }`.
