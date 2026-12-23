# Use cases — Identity: nguyên tắc bảo mật trong entity (refresh_tokens, soft delete an toàn, sự kiện, quyền chỉ-ADMIN)

**Ticket:** [backlog/0026-identity-security-principles-entities.md](../../backlog/0026-identity-security-principles-entities.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-22
**Test cases:** [test-cases.md](test-cases.md) · **API design:** [api-design-java-api.md](api-design-java-api.md) · **Mô hình dữ liệu:** [02-identity-data-model.md](../../../backend/documents/architecture/02-identity-data-model.md)
**Quyết định:** [ADR 0013](../../decisions/0013-identity-security-principles.md) (thay một phần ADR 0007 và 0009)

## Summary
Đưa phần entity/schema của sáu nguyên tắc bảo mật Identity vào code trước khi làm API: bảng `refresh_tokens` (migration `V3`), entity và repository `RefreshToken`, `@SQLRestriction("deleted_at IS NULL")` trên 5 entity xóa mềm, `SecurityEventType` 22 giá trị, cờ `PermissionCode.isAdminOnly()` và `Role.isSystemAdmin()`. **Chưa có endpoint**; "người dùng" của lát này là các service ở lát sau.

## Actors
- **Service của `identity` (lát đăng nhập, làm mới token, quản trị):** gọi method entity/repository.
- **Flyway / Hibernate:** áp `V1`+`V2`+`V3` và `validate` entity.
- **Lập trình viên / Owner:** đọc tài liệu dữ liệu để xây các lát sau.

## Use cases

### UC-1 — Schema `refresh_tokens`
- **Trigger:** ứng dụng khởi động trên DB đã chạy `V2`. **Main flow:** Flyway áp `V3` (không đụng `V1`/`V2`); `identity` có 7 bảng, 5 FK.
- **Error flows:** `token_hash` trùng hoặc dài hơn 64 → từ chối; `user_id` không tồn tại → FK từ chối; `expires_at <= created_at` → `ck_refresh_tokens_expiry`; `replaced_by` không FK.
- **Business rules:** chỉ lưu bản băm; thu hồi bằng `revoked_at`, không xóa mềm.

```mermaid
flowchart TD
  A[Ghi refresh_tokens] --> B{user_id tồn tại?}
  B -- không --> X[Từ chối FK]
  B -- có --> C{token_hash duy nhất, tối đa 64?}
  C -- không --> Y[Từ chối unique / độ dài]
  C -- có --> D{expires_at > created_at?}
  D -- không --> Z[Từ chối ck_refresh_tokens_expiry]
  D -- có --> E[Lưu]
```

### UC-2 — Enum: 22 loại sự kiện và quyền chỉ-ADMIN
- **Main flow:** service ghi sự kiện bằng `SecurityEventType` (22 giá trị, lưu `STRING`); service quản trị hỏi `PermissionCode.isAdminOnly()` và `Role.isSystemAdmin()` trước khi gán quyền.
- **Business rules:** chỉ `ROLE_MANAGE`, `PERMISSION_MANAGE` là chỉ-ADMIN; `isSystemAdmin` phân biệt hoa/thường. Việc chặn thật nằm ở service.

### UC-3 — Vòng đời `RefreshToken`
- **Main flow:** `new RefreshToken(...)` → `isUsable(now)`; xoay vòng bằng `rotate(newId, now)`; đăng xuất/thu hồi bằng `revoke(now)`.
- **Error flows:** 4 tham số đầu null → `NullPointerException`. Đúng bằng `expiresAt` là hết hạn. `revoke` lặp giữ mốc đầu.
- **Business rules:** `toString` không in `tokenHash`, `ipAddress`, `userAgent`.

```mermaid
stateDiagram-v2
    [*] --> HoatDong
    HoatDong --> DaThayThe: rotate
    HoatDong --> DaThuHoi: revoke
    HoatDong --> HetHan: now >= expiresAt
```

### UC-4 — Repository `RefreshTokenRepository`
- **Main flow:** `findByTokenHash`, `findAllByFamilyId`; `revokeAllActiveByUserId(userId, now)` và `revokeFamily(familyId, now)` trả số token vừa thu hồi, chỉ đụng token chưa thu hồi.
- **Business rules:** token đã thu hồi giữ mốc cũ; user/chuỗi khác không bị ảnh hưởng.

### UC-5 — Soft delete an toàn mặc định
- **Main flow:** sau `markDeleted` + flush, `findById`/`findAll`/`existsById`/`count`/JPQL của `User`, `Role`, `Permission`, `UserRole`, `RolePermission` không thấy bản ghi đã xóa; truy vấn bảo mật vẫn lọc tường minh; xem lịch sử bằng truy vấn native có chủ đích.

### UC-6 — Không phá cái cũ
- Seed 3/12/ma trận 3-3-12, partial unique, 4 FK cũ, `ModuleBoundaryTest`, `/actuator/health` giữ nguyên; tài liệu dữ liệu khớp `V1..V3`.
