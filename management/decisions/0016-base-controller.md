# ADR 0016: Controller kế thừa `BaseController` để dựng response

**Status:** Accepted
**Date:** 2026-12-23
**Owner:** <the Owner>
**Thay một phần:** [ADR 0010](0010-reconcile-coding-conventions.md) (đã bỏ `BaseController`).

## Context

Sau khi API đăng ký dùng dạng bao `ApiResponse` (ADR 0015), mỗi controller phải khai báo trường `ApiResponseFactory responses` rồi gọi `responses.success(...)`. Owner đề xuất để controller `extends` một lớp cơ sở cung cấp sẵn các method, như `BaseController` trong bộ quy ước tham khảo (`CODING_CONVENTIONS.md`).

## Decision

- Thêm `abstract class BaseController` trong `com.shopsphere.common.api`, cung cấp method `protected` dựng `ResponseEntity<ApiResponse<...>>`: `success(data)` (200), `created(data)` (201) và `successNoData()` (200, bao thành công không có `data`). Mọi `@RestController` kế thừa nó; không controller nào tự khai báo `ApiResponseFactory`.
- **`ApiResponseFactory` được tiêm bằng setter `@Autowired` trong chính `BaseController`** (ngoại lệ có chủ đích cho quy tắc "chỉ tiêm qua constructor", ghi trong `coding-conventions.md`). Lý do: nếu tiêm qua constructor của lớp cha thì mọi controller con phải tự viết constructor để gọi `super(...)`, không dùng được `@RequiredArgsConstructor`; setter ở lớp cha giữ constructor của lớp con chỉ chứa dependency của chính nó và vẫn dùng được `Clock` để test cố định thời gian.
- ArchUnit (chỉ mã production) bắt buộc mọi lớp `@RestController` phải kế thừa `BaseController`.
- Hợp đồng HTTP không đổi: chỉ là refactor nội bộ.

## Alternatives considered

- **Giữ tiêm `ApiResponseFactory` vào từng controller:** rõ ràng và đúng quy tắc constructor, nhưng lặp một trường và một lời gọi ở mọi controller.
- **Method `static` trên `ApiResponse`:** gọn nhưng thời gian không lấy được từ `Clock` đã tiêm, nên mất khả năng cố định giờ trong test.
- **Truyền `ApiResponseFactory` qua constructor lớp cha:** đúng quy tắc nhưng buộc mỗi controller viết constructor tay.

## Consequences

- Controller ngắn hơn và nhất quán; thêm controller mới chỉ cần `extends BaseController`.
- Một ngoại lệ có kiểm soát với quy tắc tiêm phụ thuộc, giới hạn ở `BaseController`.
- Chỉ test-only controller trong `src/test` được miễn quy tắc ArchUnit.
