# ADR 0014: `management/` nằm cùng repo sản phẩm trên GitHub

**Status:** Accepted
**Date:** 2026-12-23
**Owner:** <the Owner>
**Thay thế:** [ADR 0005](0005-git-workflow-and-repo-boundary.md) (mục "chỉ `projects/shopsphere/` là repo GitHub, `management/` không bao giờ lên GitHub") và phần bố cục thư mục của [ADR 0002](0002-monorepo-layout.md).

## Context

ADR 0002 và 0005 (2026-12-12) giả định monorepo ở `projects/shopsphere/` còn `management/` là thư mục anh em nằm ngoài repo. Thực tế khác: monorepo nằm ở thư mục gốc `shopsphere/` gồm `backend/`, `frontend/`, `infrastructure/`, `management/`; `management/` đã được commit cùng repo (`98c4852`) và đã có trên `origin/main` của repo công khai `bang270197/shopsphere`. Ngày 2026-12-23 Owner yêu cầu push và để `management/` nằm cùng repo này.

## Decision

- Repo GitHub `bang270197/shopsphere` chứa cả bốn thư mục: `backend/`, `frontend/`, `infrastructure/` và `management/` (bảng việc, ticket, ADR, định nghĩa agent, tài liệu giao hàng).
- Luồng git vẫn theo ADR 0005: trunk-based, nhánh ngắn `feat|fix|docs|chore/<module>-<slug>`, Conventional Commits, squash-merge PR. Push và mọi thao tác ra ngoài (mở PR, merge, push `main`, force-push, xóa nhánh từ xa) cần Owner đồng ý rõ từng lần.
- Vì repo **công khai**, `management/` là công khai: không được ghi bí mật, thông tin đăng nhập thật, email hay dữ liệu cá nhân vào board, ticket, ADR hay tài liệu. Dữ liệu minh họa phải là dữ liệu giả. Bí mật chỉ ở biến môi trường (`.env` bị `.gitignore`); `.env.example` chỉ có giá trị giữ chỗ.
- Mã ticket và đường dẫn `management/` được phép xuất hiện trong commit và tài liệu (không còn quy tắc "không để lộ ra repo công khai" của ADR 0005).

## Alternatives considered

- **Tách `management/` sang repo riêng (riêng tư hoặc không remote):** đúng ý ADR 0005 ban đầu, nhưng hai repo phải đồng bộ tay, ticket và code không cùng lịch sử, và `management/` đã nằm trên `origin/main`.
- **Giữ `management/` trong repo nhưng `.gitignore`:** một lần `git add -f` hoặc đổi luật là lộ; không khớp với việc nó đã được theo dõi.

## Consequences

- Người xem repo công khai thấy được kế hoạch, ADR và quy trình làm việc của dự án; đó là chủ ý (dự án học tập).
- Trước mỗi lần push cần quét nhanh bí mật và dữ liệu cá nhân trong phần thay đổi (đã làm cho đợt này: không phát hiện).
- ADR 0002 và 0005 giữ nguyên làm lịch sử, thêm ghi chú trạng thái trỏ tới ADR này.
