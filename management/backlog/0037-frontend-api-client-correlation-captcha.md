# Backlog 0037: Frontend — API client gửi `X-Client-Message-Id`, hiển thị mã tham chiếu khi lỗi, CAPTCHA ở login

**Status:** Open (ghi nhớ — Owner chốt làm sau, chưa giao việc)
**Priority:** High   <!-- backend login đã bắt buộc CAPTCHA + header; web nối API thật sẽ hỏng nếu thiếu -->
**Surfaces:** app
**Doc tier:** Light
**Test cases:** PM (BA) viết khi bắt đầu
**Opened:** 2026-12-28
**Reported by:** Owner

## Context

ADR 0018: mọi request vào `/api/**` (trừ `OPTIONS`) bắt buộc `X-Client-Message-Id` dạng `<tiền tố>-<17 chữ số>`; thiếu/sai → `400 CLIENT_MESSAGE_ID_INVALID`. Backend trả lại cùng giá trị trong response header và ghi vào log (`%X{clientMessageId}`), CORS đã expose. ADR 0023 / ticket 0035: login v2.0 bắt buộc CAPTCHA, lấy từ `POST /api/v1/auth/captcha`. Frontend hiện chạy trên mock (`src/lib/api`), chưa gửi gì trong hai thứ này. Mục đích của Owner: khi lỗi, mở F12 là lấy được `x-client-message-id` để truy vết trong log.
**Auto-persisted:** No — Owner yêu cầu ghi nhớ để làm sau.

## Goal & non-goals

- Goal 1: typed API client tự sinh `X-Client-Message-Id` (ví dụ `web-` + 17 chữ số timestamp đến mili giây), mỗi request một mã mới, gửi cho mọi lời gọi.
- Goal 2: khi lỗi, UI hiển thị "Mã tham chiếu: …" (toast/trang lỗi) kèm nút copy, và `console.error` kèm mã. Request Headers và Response Headers trong F12 đều có cùng giá trị.
- Goal 3: trang login gọi `POST /api/v1/auth/captcha`, hiển thị ảnh (`image` PNG Base64), gửi `captchaId` + đáp án khi login, làm mới khi hết hạn (`expiresIn`) hoặc sai.
- Non-goal: nối các màn khác vào API thật; hiển thị lỗi 429 (chờ ticket 0036).

## Plan

- app: theo `backend/documents` và `docs/backlog-0035-identity-captcha/api-design-java-api.md` làm hợp đồng; dừng và báo nếu có xung đột.
- Việc `ops` (`.env.example`, font trong Docker cho CAPTCHA) đã ghi ở 0035, không thuộc ticket này.

## Outcome

<!-- filled post-execution -->
