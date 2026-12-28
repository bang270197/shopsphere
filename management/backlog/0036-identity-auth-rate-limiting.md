# Backlog 0036: Rate limiting cho các API auth (429 + Retry-After)

**Status:** Open (ghi nhớ — Owner chốt làm sau, chưa giao việc)
**Priority:** Medium
**Surfaces:** java-api
**Doc tier:** Full   <!-- thêm hợp đồng 429 mà client dựa vào -->
**Doc lead:** java-api
**Test cases:** PM (BA) viết khi bắt đầu; đánh số lại từ TC-55 theo `decisions/CANDIDATES.md`
**Opened:** 2026-12-28
**Reported by:** Owner

## Context

Các ticket 0028–0035 đều để rate limiting lại. Thiếu nó, kẻ tấn công vẫn cố tình khóa tài khoản người khác (0031), dò tài khoản qua 409 (0028), dò mật khẩu hiện tại bằng access token bị đánh cắp (0034) và spam sinh CAPTCHA (0035). Các mục chi tiết nằm sẵn trong `decisions/CANDIDATES.md`.
**Auto-persisted:** No — Owner yêu cầu ghi nhớ để làm sau (contract 429 + product decision, cần Owner duyệt thiết kế trước khi làm).

## Goal & non-goals

- Goal: giới hạn tần suất cho `register`, `login`, `captcha`, `logout`, `me`, `change-password`; theo IP và theo identifier/User ID, độc lập với khóa tài khoản; `429 TOO_MANY_REQUESTS` + `Retry-After` (mã lỗi đã khai báo ở 0031); bộ nhớ trong trước, Redis khi có nhiều máy chủ.
- Non-goal: Redis/đa máy chủ; thay đổi cơ chế khóa tài khoản.
- Lưu ý: IP sự kiện dùng `getRemoteAddr()`; sau reverse proxy phải cấu hình `forward-headers-strategy` trước khi tin `X-Forwarded-For`.

## Plan

- java-api: thiết kế (ADR) → cài đặt → test; ngưỡng cụ thể do Owner chốt trong ADR.
- Out of scope: frontend hiển thị 429 (thuộc 0037 hoặc ticket sau).

## Outcome

<!-- filled post-execution -->
