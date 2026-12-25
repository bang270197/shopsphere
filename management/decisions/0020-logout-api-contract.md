# ADR 0020: Hợp đồng API đăng xuất (`POST /api/v1/auth/logout`), xác thực Bearer tối thiểu

**Status:** Accepted
**Date:** 2026-12-25
**Owner:** <the Owner>
**Căn cứ:** thiết kế của Owner [design-logout.md](design-logout.md) (v1.0), [ADR 0013](0013-identity-security-principles.md), [ADR 0015](0015-register-api-contract-and-api-conventions.md), [ADR 0018](0018-logging-log4j2-and-request-correlation.md), [ADR 0019](0019-login-api-contract.md).

## Context
Owner giao thiết kế logout và yêu cầu triển khai. Thiết kế nhắc tới bảng `refresh_sessions` (chưa có) và giả định đã có bộ lọc xác thực access token (lát 4, chưa làm). Owner chốt qua hội thoại 2026-12-25 bốn điểm lệch dưới đây; các phần chưa làm được ghi lại để bổ sung sau.

## Decision
Giữ nguyên thiết kế của Owner (đăng xuất mọi thiết bị, `userId` lấy từ `sub`, cookie refresh không bắt buộc, idempotent, `200` với mọi trạng thái user miễn JWT hợp lệ, thu hồi và ghi sự kiện `LOGOUT` trong cùng một transaction, luôn xóa cookie khi thành công) trừ các điểm sau.

1. **Dùng `identity.refresh_tokens` (V3), không tạo `refresh_sessions`.** Một "session" = một `family_id`. Logout thu hồi (đặt `revoked_at`) mọi token của user chưa thu hồi và chưa hết hạn; `revokedSessions` = số `family_id` có ít nhất một token bị thu hồi trong lần gọi này. Không thêm cột `status`/`revocation_reason`; lý do (`LOGOUT_ALL`) nằm trong metadata của sự kiện `LOGOUT`. Không cần migration (nếu java-api thấy bắt buộc phải thêm thì dừng và hỏi Owner).
2. **Làm bộ xác thực Bearer tối thiểu trong ticket này** (Nimbus đã có từ 0031): kiểm chữ ký HS256, `iss`, `aud`, `exp`, `sub` là UUID, và đúng loại access token. Áp cho `POST /api/v1/auth/logout`; các endpoint khác giữ nguyên hành vi hiện tại. Bộ lọc **không** tra trạng thái user (DISABLED, xóa mềm vẫn đăng xuất được). Lát 4 sẽ mở rộng (`@PreAuthorize`, tra trạng thái cho API nghiệp vụ).
3. **Mã lỗi theo design, thêm vào `ErrorCode`:** `MISSING_ACCESS_TOKEN`, `INVALID_ACCESS_TOKEN`, `ACCESS_TOKEN_EXPIRED`, `UNSUPPORTED_TOKEN_TYPE` (đều 401), thông điệp tiếng Việt, dạng bao ADR 0015; entry point trả bao JSON. `X-Client-Message-Id` vẫn bắt buộc (ADR 0018). Mã `TOO_MANY_REQUESTS` đã khai báo ở 0031, chưa dùng.
4. **Rate limiting không làm ở ticket này** (design mục 8.7 chỉ "đề xuất"); gộp vào ticket rate limiting chung cho đăng ký, đăng nhập, đăng xuất (xem `CANDIDATES.md`).
5. Sự kiện `LOGOUT` đã có trong `SecurityEventType`; metadata `{scope: ALL_DEVICES, revokedSessions}`; IP dùng `getRemoteAddr()` như ADR 0019; không ghi token, cookie vào log hay sự kiện; `userId` đưa vào MDC.

## Chưa làm, ghi lại để bổ sung sau
- Rate limiting theo IP và user (mục 8.7).
- Thu hồi access token ngay (denylist `jti` / token version): MVP chấp nhận access token còn sống tối đa 15 phút (mục 8.5).
- Kiểm thử đồng thời Refresh và Logout (TC LOGOUT-15/16 chỉ làm đầy đủ khi có API refresh, lát 6; ở ticket này kiểm phía logout: sau commit không còn token chưa thu hồi).
- Frontend: nút đăng xuất, xóa trạng thái đăng nhập, `credentials: include`.
- Kiểm tra `Origin` bổ sung (mục 8.6) và `Secure`/`SameSite` theo môi trường triển khai thật.
