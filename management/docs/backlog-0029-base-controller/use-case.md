# Use case — BaseController và @ApiVersion (ticket 0029)

**Ticket:** [backlog/0029-base-controller.md](../../backlog/0029-base-controller.md) · **Tier:** Light · **Date:** 2026-12-23
Refactor nội bộ: **không có use case người dùng mới**, hành vi HTTP hiện có giữ nguyên. Đây là use case của lập trình viên backend.

## Actors
- **Lập trình viên backend:** viết controller mới và (sau này) nâng một chức năng lên v2.
- **Client (storefront):** không thấy khác biệt; mọi endpoint hiện có vẫn ở `/api/v1`.

## UC-1: Thêm controller mới
Lập trình viên cho controller `extends BaseController` và trả `success(data)`, `created(data)` hoặc `successNoData()`; không khai báo `ApiResponseFactory`. Build đỏ nếu bỏ `extends BaseController` (ArchUnit).

```mermaid
flowchart TD
    A[Viết XxxController] --> B{extends BaseController?}
    B -- Không --> X[ArchUnit ControllerRulesTest đỏ]
    B -- Có --> C[Trả success / created / successNoData]
    C --> D[Response bao ApiResponse, 200 hoặc 201]
```

## UC-2: Nâng một chức năng lên v2 (cơ chế, chưa có v2 thật)
Tạo controller riêng `@ApiVersion(2)` + DTO `dto/v2`, thêm `2` vào `ApiVersion.SUPPORTED_VERSIONS`, mở tường minh đường dẫn công khai trong `SecurityConfig`. Controller v1 không bị ảnh hưởng.

```mermaid
flowchart TD
    A[Controller có @ApiVersion?] -- Không --> V1[Tiền tố /api/v1]
    A -- "Có, n thuộc SUPPORTED_VERSIONS" --> VN["Tiền tố /api/v(n)"]
    A -- "Có, n ngoài danh sách" --> X[ArchUnit ControllerRulesTest đỏ]
```
