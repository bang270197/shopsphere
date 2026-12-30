# Use cases — Identity: xóa mềm user `DELETE /api/v1/users/{id}`

**Ticket:** [backlog/0042-identity-delete-user-api.md](../../backlog/0042-identity-delete-user-api.md) · **Surfaces:** java-api · **Tier:** Full · **Date:** 2026-12-29
Hợp đồng: [design](../../decisions/design-delete-user.md) + [ADR 0028](../../decisions/0028-delete-user-api-contract.md) (mâu thuẫn thì ADR 0028 thắng). Test cases: [test-cases.md](test-cases.md) (XD-01..38).

## Summary
Người có quyền `user:delete` (ADMIN) xóa **mềm** một tài khoản: đặt `deleted_at`/`updated_at`, thu hồi mọi refresh token còn hiệu lực, ghi một sự kiện `ACCOUNT_DELETED`, giữ nguyên `user_roles` và dữ liệu (không xóa vật lý), username/email bị "đốt" vĩnh viễn. Không tự xóa mình, không xóa ADMIN ACTIVE cuối cùng. Không khôi phục trong MVP.

## Actors
- **ADMIN / người có `user:delete`:** người gọi (danh tính từ `sub`, chỉ kiểm permission, không kiểm thêm role ADMIN, ADR 0028 điểm 3).
- **Người dùng bị xóa:** mất khả năng đăng nhập và refresh; access token đã cấp còn dùng được tới `exp` (tối đa 15 phút).
- **Người không có quyền / chưa đăng nhập:** bị từ chối.
- **Hệ thống đăng nhập, API danh sách/chi tiết/cập nhật user:** coi user đã xóa là không tồn tại.

## Use cases

### UC-1 — Xóa user (ACTIVE, LOCKED hoặc DISABLED)
- **Actor:** ADMIN · **Preconditions:** token hợp lệ có `user:delete`; đích tồn tại, chưa xóa mềm, khác người gọi · **Trigger:** `DELETE /users/{id}` (không body).
- **Main flow:** 1. Kiểm `X-Client-Message-Id`, token, `user:delete`. 2. `id` đúng UUID chặt. 3. Tra đích còn tồn tại, rồi kiểm không phải chính mình. 4. Transaction: khóa dòng đích, kiểm lại, (ADMIN ACTIVE) bảo vệ ADMIN cuối, `UPDATE deleted_at/updated_at`, thu hồi token, ghi `ACCOUNT_DELETED`. 5. Commit, trả `200 {id, deleted:true, deletedAt, revokedSessions}`.
- **Alternative / error flows:** thiếu quyền `403`; sai UUID `400`; không có/đã xóa `404`; tự xóa `403 SELF_DELETE_NOT_ALLOWED`; ADMIN cuối `409`; DB tạm thời lỗi `503`; lỗi giữa transaction → rollback toàn bộ, `500`.
- **Postconditions:** `deleted_at = updated_at = data.deletedAt`; `revokedSessions` token chuyển sang thu hồi; đúng một sự kiện; `user_roles` nguyên; dòng `users` còn nguyên.

### UC-2 — Bảo vệ ADMIN ACTIVE cuối cùng
- **Trigger:** đích là ADMIN `ACTIVE` mà không còn ADMIN ACTIVE nào khác. Writer lấy `pg_advisory_xact_lock` (sau khóa dòng đích) rồi đếm; 0 → `409 LAST_ACTIVE_ADMIN_PROTECTED`, không ghi gì. ADMIN `LOCKED`/`DISABLED` không làm giảm số ADMIN hoạt động nên xóa được.
- **Đua ghi:** hai ADMIN xóa nhau (hoặc một xóa một khóa) đồng thời: khóa advisory dùng chung tuần tự hóa, một bên thắng, bên kia `409`/`404`; luôn còn ≥ 1 ADMIN ACTIVE.

### UC-3 — Xóa đồng thời cùng một user
- Hai request cùng `{id}`: request đến sau chờ khóa dòng, thấy dòng đã xóa mềm → `404`. Một `200`, một `404`, đúng một sự kiện, `revokedSessions` không đếm trùng.

### UC-4 — Hệ quả sau khi xóa
- `GET /users` không liệt kê; `GET`/`PATCH /users/{id}` → `404`; đăng nhập bị từ chối như user không tồn tại; refresh token đã thu hồi; đăng ký lại hoặc `PATCH` sang username/email cũ → `409` (V4). Access token cũ còn dùng được tới `exp` (hệ quả ADR 0028, ghi nhận).

### UC-5 — Cấp quyền `user:delete` (migration V5)
- Flyway V5 chèn quyền `user:delete` và cấp cho `ADMIN` (13 quyền); an toàn trên DB đã có dữ liệu; STAFF/CUSTOMER không đổi. ADMIN đăng nhập sau V5 có `user:delete` trong `perms`.

## Flowchart — xử lý một request xóa
```mermaid
flowchart TD
    A[DELETE /users/id] --> B{X-Client-Message-Id hợp lệ?}
    B -- không --> E1[400 CLIENT_MESSAGE_ID_INVALID]
    B -- có --> C{Bearer token hợp lệ?}
    C -- không --> E2[401 mã token]
    C -- có --> D{perms có user:delete?}
    D -- không --> E3[403 FORBIDDEN]
    D -- có --> F{id là UUID?}
    F -- không --> E4[400 INVALID_UUID]
    F -- có --> G{User tồn tại và chưa xóa?}
    G -- không --> E5[404 USER_NOT_FOUND]
    G -- có --> H{sub == id?}
    H -- có --> E6[403 SELF_DELETE_NOT_ALLOWED]
    H -- không --> T[BEGIN: khóa dòng đích FOR UPDATE]
    T --> I{Còn dòng chưa xóa?}
    I -- không --> E5
    I -- có --> J{Đích là ADMIN ACTIVE?}
    J -- có --> K[Khóa advisory, đếm ADMIN ACTIVE khác]
    K --> L{Còn ít nhất 1?}
    L -- không --> E7[ROLLBACK, 409 LAST_ACTIVE_ADMIN_PROTECTED]
    L -- có --> M[UPDATE deleted_at, updated_at]
    J -- không --> M
    M --> N[Thu hồi refresh token]
    N --> O[Ghi ACCOUNT_DELETED]
    O --> P[COMMIT]
    P --> Q[200 id, deleted, deletedAt, revokedSessions]
```

## State diagram — vòng đời tài khoản
```mermaid
stateDiagram-v2
    [*] --> ACTIVE: đăng ký
    ACTIVE --> LOCKED: PATCH status LOCKED
    ACTIVE --> DISABLED: PATCH status DISABLED
    LOCKED --> ACTIVE: PATCH status ACTIVE
    DISABLED --> ACTIVE: PATCH status ACTIVE
    LOCKED --> DISABLED: PATCH
    DISABLED --> LOCKED: PATCH
    ACTIVE --> DELETED: DELETE (không phải ADMIN cuối)
    LOCKED --> DELETED: DELETE
    DISABLED --> DELETED: DELETE
    DELETED --> [*]: không khôi phục, username/email không tái dùng
```
