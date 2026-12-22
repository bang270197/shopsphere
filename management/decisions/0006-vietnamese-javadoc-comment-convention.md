# ADR 0006: Quy ước comment — Javadoc tiếng Việt ngắn gọn cho mỗi class và method

**Status:** Accepted
**Date:** 2026-12-22
**Owner:** <the Owner>

## Context

ShopSphere là dự án học tập. Owner muốn đọc backend từng chức năng, từng API và hiểu được vì sao code viết như vậy. Quy ước cũ trong `backend/documents/coding-conventions.md` ("explain *why*, not *what*") thiên về code sản xuất và không đủ cho mục tiêu này. Agent `java-api` coi tài liệu đó là luật nên sẽ dừng khi có xung đột, vì vậy quy ước phải được sửa ở nguồn.

## Decision

- Mỗi **class và method** có Javadoc **tiếng Việt, ngắn gọn**, nêu **vai trò** và **lý do** tồn tại.
- **Comment inline** chỉ đặt ở chỗ khó hiểu: JWT, transaction, validation, kiểm tra quyền, truy vấn phức tạp.
- Tên class, method, biến giữ **tiếng Anh**.
- Không kể lại lịch sử ticket trong code.

## Alternatives considered

- **Giữ "why, not what":** gọn, nhưng không giúp người học hiểu vai trò của từng thành phần.
- **Comment dày, giải thích cả khái niệm Spring:** dễ học lúc đầu nhưng code rối, comment nhanh lỗi thời và khó bảo trì.

## Consequences

- Người đọc nắm vai trò của từng class/method mà không cần mở tài liệu khác.
- Mỗi thay đổi code phải giữ Javadoc đúng; Javadoc sai còn tệ hơn không có.
- PM kiểm tra khi nghiệm thu: mọi class và method mới đều có Javadoc tiếng Việt.
