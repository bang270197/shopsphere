# ADR 0024: Hợp đồng API `GET /api/v1/users` (danh sách user)

**Status:** Accepted
**Date:** 2026-12-28
**Owner:** Owner (bang270197)

## Context
Owner viết thiết kế [ShopSphere_List_Users_API_Design_v1.0.md](ShopSphere_List_Users_API_Design_v1.0.md) (Request/Response/Error Contract đã chốt). Đối chiếu với code và ADR 0013–0023, PM hỏi Owner ba điểm (2026-12-28); phần còn lại theo design. Mâu thuẫn thì ADR 0024 thắng.

## Decision
Triển khai đúng design, trừ:
1. **Quyền `user:read` kiểm bằng claim `perms` của access token** (Owner chốt), không đọc DB mỗi request. Thiếu quyền → `403 FORBIDDEN`. Bộ xác thực Bearer (ADR 0020) mở rộng cho `GET /api/v1/users`; bộ lọc không tra trạng thái user.
2. **Hoãn `429 TOO_MANY_REQUESTS`** (Owner chốt): không cài ở ticket này; gộp `GET /users` vào ticket rate limiting chung (0036). Mã lỗi đã khai báo nên hợp đồng không đổi.
3. **`status` lọc theo cột `status` trong DB** (Owner chốt), không theo trạng thái hiệu lực. User bị khóa tạm đã hết `locked_until` vẫn hiện `LOCKED` cho tới khi họ đăng nhập lại (mở khóa lười, ADR 0019).
4. **Bắt buộc `X-Client-Message-Id`** như mọi `/api/**` (ADR 0018); thiếu → 400 `CLIENT_MESSAGE_ID_INVALID` trước 401.
5. **Mặc định theo quy ước (PM, không đổi hợp đồng):** `keyword` thoát ký tự `%`, `_`, `\` của LIKE; giá trị `status`/`role` sai chữ hoa/thường hoặc không có trong danh sách → `400 VALIDATION_ERROR`; `page`/`size` không phải số nguyên → `400 VALIDATION_ERROR`; không có tham số sắp xếp từ client; `roles` lấy bằng một truy vấn gộp (không N+1); không dùng Entity làm response; kiểu `pagination` đặt ở `common/api` để các API danh sách sau dùng lại.
6. Không migration (cần thì dừng và hỏi); `Cache-Control: no-store`.
7. **Bổ sung sau QA (Owner chốt 2026-12-28):** `status`, `role`, `keyword` rỗng hoặc chỉ khoảng trắng = không lọc (`200`), giữ nguyên hành vi đã build; `keyword` tối đa 100 ký tự sau khi trim, vượt → `400 VALIDATION_ERROR`; lỗi `500` thay vì `503` khi DB dừng giữa truy vấn được chấp nhận như 0033 (kế thừa từ 0031/0032).

## Consequences
- Đổi quyền hoặc vô hiệu hóa/xóa một ADMIN chỉ có hiệu lực sau khi access token của họ hết hạn (tối đa 15 phút); trong khoảng đó họ vẫn xem được danh sách. Chấp nhận trong MVP, cùng mức với ADR 0022.
- Danh sách có thể hiện `LOCKED` cho tài khoản thực tế đã hết hạn khóa.
- Chưa có giới hạn tần suất: ADMIN (hoặc token bị đánh cắp) kéo được dữ liệu user không giới hạn tốc độ cho tới khi xong 0036.
