# ADR 0021: Hợp đồng API `GET /api/v1/auth/me`

**Status:** Accepted
**Date:** 2026-12-25
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [design-auth-me.md](design-auth-me.md) (v1.0, Design Approved). Khi đối chiếu với code và các ADR 0015–0020, PM tìm ra vài điểm mâu thuẫn hoặc lệch quy ước; Owner chốt ngày 2026-12-25. Bản này ghi các điểm lệch có chủ ý; mâu thuẫn thì ADR 0021 thắng, phần còn lại theo design.

## Decision
Triển khai đúng design-auth-me.md, trừ các điểm sau:
1. **User đã xóa mềm → `403 ACCOUNT_NOT_ACTIVE`** (theo mục 3, 5.3 và test #10). Câu SQL mục 7.1 lọc `deleted_at IS NULL` chỉ là minh họa: truy vấn user **không** lọc `deleted_at`, service kiểm `deleted_at` và `status`. Không có bản ghi → `401 INVALID_ACCESS_TOKEN`.
2. **Khóa tạm do đăng nhập sai (`locked_until`, `status` vẫn `ACTIVE`) vẫn được gọi `/me`** → 200. Chỉ `status = ACTIVE` và chưa xóa mềm mới qua. Khóa tạm chỉ chặn đăng nhập mới.
3. **Thông điệp lỗi tiếng Việt** như các mã khác (design viết tiếng Anh).
4. **Mã mới `ACCOUNT_NOT_ACTIVE`** (403) trong `ErrorCode`. `INVALID_REQUEST`, `INTERNAL_SERVER_ERROR`, `SERVICE_UNAVAILABLE` dùng mã đã có; lỗi DB tạm thời → 503, lỗi khác → 500 (như logout).
5. **Bộ xác thực Bearer của ADR 0020 mở rộng cho `GET /api/v1/auth/me`**; `/me` bắt buộc `X-Client-Message-Id` như mọi `/api/**` (ADR 0018). Thiếu → 400 trước cả 401.
6. Vai trò lấy từ DB (không dùng claim `roles` của JWT); `Cache-Control: no-store`; không ghi sự kiện bảo mật.

## Consequences
- Token của user bị khóa tay/vô hiệu hóa vẫn đăng xuất được nhưng không đọc được `/me`: client nhận 403 và xóa trạng thái đăng nhập.
- Token còn hạn của user khóa tạm vẫn dùng được `/me` tối đa 15 phút.
- Ngoài phạm vi, ghi `CANDIDATES.md`: rate limiting (429), frontend (API client, hiển thị, xử lý 401/403), `@PreAuthorize` cho API khác.
