# ADR 0011: Cột hồ sơ khách hàng ở lại trong `identity.users`; username do người dùng nhập; thêm sự kiện `REGISTERED`

**Status:** Accepted — một phần được thay bởi [ADR 0015](0015-register-api-contract-and-api-conventions.md) (email giữ nguyên hoa/thường; `REGISTERED` → `USER_REGISTERED`)
**Date:** 2026-12-22
**Owner:** <the Owner>
**Thay một phần:** [ADR 0009](0009-adopt-identity-access-design-v1.md) (bullet về cột của `users`).

## Context

Tài liệu Identity Design v1.0 bỏ `full_name`, `phone`, `gender`, `birth_date` khỏi `users` và nhắc một schema `customer` mà ADR 0003 chưa có. Form đăng ký của frontend (ticket 0012) gửi `name` và `phone`, đăng nhập bằng email. Owner được hỏi 3 điểm và đã trả lời (2026-12-22).

## Decision

1. **Các cột hồ sơ quay lại bảng `users`:** `full_name varchar(150) NOT NULL`, `phone varchar(10) NOT NULL CHECK (phone ~ '^0[0-9]{9}$')`, `gender varchar(10) NULL CHECK (gender IN ('MALE','FEMALE','OTHER'))`, `birth_date date NULL`. Không tạo module/schema `customer` ở giai đoạn này. Số điện thoại **không** unique. Sổ địa chỉ vẫn để ticket riêng sau.
2. **`username` do người dùng nhập khi đăng ký** (giữ `NOT NULL`, unique không phân biệt hoa/thường trong bản ghi chưa xóa). Đăng nhập được bằng username hoặc email. Frontend sẽ thêm một ô username khi nối backend thật.
3. **Thêm `REGISTERED` vào `SecurityEventType`** (11 giá trị). DB không check cột `event_type` nên không đổi schema vì điểm này.

Ba điểm mở nhỏ được chốt cùng đợt (PM đề xuất, Owner không phản đối): `status = LOCKED` là ADMIN khóa thủ công, còn khóa tạm do đăng nhập sai chỉ đặt `locked_until` (`status` vẫn `ACTIVE`); email lưu chữ thường và đã cắt khoảng trắng, username chỉ cắt khoảng trắng; hành vi nghiệp vụ của entity là method có tên (không setter rời).

## Alternatives considered

- **Module/schema `customer` riêng:** đúng tài liệu v1.0 nhưng thêm một module (ADR mới, ticket mới, lát đăng ký phải ghi hai nơi) khi chưa có nhu cầu tách.
- **Bỏ hồ sơ khỏi MVP:** frontend phải bỏ họ tên và SĐT, mất dữ liệu cần cho giao hàng.
- **Sinh username từ email, hoặc cho `username` NULL:** trái ý Owner hoặc phải sửa tài liệu v1.0 nhiều hơn.

## Consequences

- **`V2` được sửa tại chỗ lần nữa** (vẫn chưa commit, nên chưa phá bất biến); dev nào đã chạy `V2` phải xóa DB dev.
- Tài liệu Identity v1.0 lệch một chỗ (mục 5.1 `users`); tài liệu dữ liệu `02-identity-data-model.md` ghi rõ phần khác biệt này, trỏ về ADR này.
- Dữ liệu cá nhân nằm trong `users` nên `toString`, log và response phải tiếp tục không lộ `passwordHash`; `phone`/`email` không được ghi vào `metadata` của sự kiện bảo mật.
- Khi có module hồ sơ/địa chỉ riêng sau này, di chuyển cột bằng migration mới.
