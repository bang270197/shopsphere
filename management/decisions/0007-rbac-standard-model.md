# ADR 0007: Phân quyền theo RBAC chuẩn

**Status:** Accepted — một phần được thay bởi [ADR 0009](0009-adopt-identity-access-design-v1.md) (danh sách bảng/cột, xóa mềm, mã quyền, bỏ `refresh_tokens`); mô hình RBAC chuẩn vẫn giữ; chiến lược token do [ADR 0013](0013-identity-security-principles.md) thay
**Date:** 2026-12-22
**Owner:** <the Owner>

## Context

Module `identity` cần biết "ai đang gọi" và "được làm gì". Frontend (ticket 0017, 0023) đang mô phỏng 3 loại người dùng (khách, `STAFF`, `ADMIN`) cùng 11 quyền chi tiết, và cho chỉnh quyền riêng từng nhân viên. Tài liệu backend cũ chỉ ghi 2 vai trò (`CUSTOMER`, `ADMIN`). Owner muốn áp dụng mô hình RBAC để học đúng bản chất.

## Decision

Dùng **RBAC chuẩn** trong schema `identity`: `users`, `roles`, `permissions`, `role_permissions`, `user_roles`. Quyền gắn vào vai trò; người dùng chỉ được gán vai trò; quyền hiệu lực là hợp quyền của các vai trò. Thêm `user_security_events` (nhật ký bảo mật, chỉ ghi thêm) và `refresh_tokens`. Seed 3 vai trò (`CUSTOMER`, `STAFF`, `ADMIN`) và 11 quyền khớp danh sách frontend. Token chỉ chứa `userId` và vai trò; quyền nạp từ DB mỗi request.

Thiết kế đầy đủ: `docs/superpowers/specs/2026-12-22-identity-rbac-design.md`.

## Alternatives considered

- **RBAC + bảng `user_permissions` (quyền riêng từng người):** khớp frontend hiện tại nhưng có hai cơ chế chồng nhau, dễ lệch và khó học.
- **Vai trò/quyền trong enum:** đơn giản nhưng đổi quyền phải deploy lại, không còn là RBAC.

## Consequences

- Backend và frontend dùng chung một khái niệm; muốn một nhóm quyền riêng thì tạo vai trò mới.
- **Thay đổi hợp đồng phía frontend (chưa làm):** màn "chỉnh quyền từng nhân viên" của ticket 0023 phải đổi thành "đổi vai trò nhân viên" và "quản lý vai trò". Cần ticket riêng khi nối frontend với backend thật (xem `CANDIDATES.md`).
- Mỗi request thêm một truy vấn quyền; đổi lại vô hiệu hóa tài khoản và đổi vai trò có hiệu lực ngay.
- Sau migration đầu chưa có `ADMIN` nào; cách tạo `ADMIN` đầu tiên là một quyết định còn mở (xem `CANDIDATES.md`).
