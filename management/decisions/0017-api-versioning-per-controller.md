# ADR 0017: Phiên bản API theo từng controller (`@ApiVersion`)

**Status:** Accepted
**Date:** 2026-12-23
**Owner:** <the Owner>
**Thay một phần:** [ADR 0015](0015-register-api-contract-and-api-conventions.md) điểm 1 ("`ApiPrefixConfig` thêm `/api/v1` cho mọi controller").

## Context

`ApiPrefixConfig` gắn cứng tiền tố `/api/v1` cho mọi `@RestController`, nên nâng một chức năng lên v2 sẽ kéo cả hệ thống theo. Owner hỏi cơ chế nào cho phép chỉ một chức năng lên v2 mà không ảnh hưởng các API khác, và chọn hướng dưới đây (2026-12-23).

## Decision

- Thêm annotation `@ApiVersion(int value)` trong `common/api`, đặt trên **lớp controller**; **mặc định là 1** khi không có annotation. Controller không bao giờ viết số phiên bản vào `@RequestMapping`.
- `ApiPrefixConfig` đăng ký **một tiền tố cho mỗi phiên bản được hỗ trợ**, chọn controller theo giá trị `@ApiVersion` (`/api/v1` cho phiên bản 1, `/api/v2` cho phiên bản 2...). Danh sách phiên bản hỗ trợ là một hằng số duy nhất. `/actuator/**` không đổi.
- **Đơn vị phiên bản là cả controller**: các endpoint có thể tiến hóa độc lập phải nằm ở controller riêng.
- Các phiên bản **dùng chung `Service`**; chỉ controller và DTO có bản riêng (`dto/v2/...`). Nếu v2 đổi quy tắc nghiệp vụ thì phải đánh giá riêng, vì v1 và v2 cùng chạy.
- **`SecurityConfig` mở tường minh từng phiên bản** (không dùng ký tự thay thế cho số phiên bản), nên đường dẫn mới không được mở âm thầm.
- **`ApiResponse` và `ErrorCode` dùng chung mọi phiên bản.** Đổi dạng bao hoặc mã lỗi là thay đổi phá vỡ toàn hệ thống, không giải quyết bằng cơ chế này mà cần một quyết định riêng.
- **Vòng đời:** khi ra bản mới của một chức năng, bản cũ giữ nguyên cho tới khi client chuyển hết và trả thêm header `Deprecation` và `Sunset`; test hồi quy cho cả hai bản.
- ArchUnit: mọi `@RestController` hoặc không có `@ApiVersion` hoặc có giá trị thuộc danh sách phiên bản hỗ trợ.
- Chưa có v2 nào; hành vi hiện tại (mọi thứ ở `/api/v1`) **không đổi**.

## Alternatives considered

- **Viết `/v1/...` vào từng `@RequestMapping`:** đơn giản nhưng quên là ra đường dẫn không có phiên bản và số `v1` lặp ở mọi controller.
- **Phiên bản qua header hoặc `Accept`:** khó thử bằng `curl` và xung đột với việc API đã bỏ qua `Accept` (ticket 0027).
- **Versioning có sẵn của Spring Framework 7:** theo hiểu biết hiện tại chỉ có từ Spring Framework 7 (Spring Boot 4), dự án đang dùng Spring Boot 3.5; có thể chuyển sang khi nâng cấp, cơ chế annotation không phải bỏ đi.

## Consequences

- Nâng một chức năng lên v2 chỉ cần controller mới `@ApiVersion(2)` và DTO v2; các endpoint v1 không đổi.
- Thêm một annotation và một quy tắc ArchUnit để duy trì; chi phí nhỏ.
- Phải cập nhật `SecurityConfig` mỗi khi có phiên bản mới của một endpoint công khai.
