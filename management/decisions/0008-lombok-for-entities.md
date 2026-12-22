# ADR 0008: Dùng Lombok để bỏ code lặp trong entity

**Status:** Accepted
**Date:** 2026-12-22
**Owner:** <the Owner>

## Context

Entity JPA của `identity` (ticket 0024) viết tay getter, constructor rỗng và constructor đầy đủ, làm file dài và che mất phần quan trọng (cột, quan hệ, ràng buộc). Owner muốn tận dụng Lombok để code gọn, dễ đọc và dễ bảo trì. ADR 0004 chưa có Lombok trong stack.

## Decision

Thêm **Lombok** (phiên bản do Spring Boot quản lý) vào `backend`, dùng cho entity và DTO:
- Entity: `@Getter`, `@NoArgsConstructor(access = AccessLevel.PROTECTED)` (JPA cần), constructor/builder do Lombok sinh cho các trường bắt buộc; `@Setter` chỉ đặt ở từng trường thật sự được phép đổi, không đặt ở cấp class.
- **Cấm `@Data` và `@EqualsAndHashCode` tự động trên entity JPA** (so sánh theo mọi trường làm hỏng quan hệ lazy và tập hợp); `equals/hashCode` viết tay theo khóa nghiệp vụ khi cần (ví dụ `Permission` theo `code`).
- `@ToString` trên entity phải `exclude` các trường nhạy cảm (`passwordHash`, token) và các quan hệ lazy/tập hợp, hoặc không dùng.
- Logic nghiệp vụ trong entity (ví dụ `touch()`) vẫn viết tay, có Javadoc tiếng Việt (ADR 0006). Lombok chỉ thay phần lặp, không thay Javadoc: class vẫn có Javadoc; trường/ phương thức do Lombok sinh không cần Javadoc riêng.

## Alternatives considered

- **Java record cho entity:** JPA không hỗ trợ record làm entity.
- **Viết tay như hiện tại:** an toàn nhưng dài, che mất cấu trúc dữ liệu.
- **`@Data` cho tiện:** sinh `equals/hashCode/toString` nguy hiểm cho entity (lazy loading, lộ `passwordHash` qua log).

## Consequences

- Entity ngắn hơn nhiều; người học thấy ngay cột và quan hệ.
- Người đọc cần biết Lombok (annotation processor); IDE cần bật plugin/annotation processing.
- Phải canh hai bẫy: `@ToString` làm lộ dữ liệu nhạy cảm và `@EqualsAndHashCode` trên entity.
