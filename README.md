# ShopSphere

Website bán hàng gồm frontend và backend, xây dựng như một dự án học tập.
Giai đoạn đầu backend là **Modular Monolith**; sau đó sẽ tách dần thành **microservices**.

> **Trạng thái:** đang khởi tạo. Hiện mới có các file cấu hình gốc của repository;
> `backend/`, `frontend/` và `infrastructure/` sẽ được dựng ở các bước tiếp theo.

## Công nghệ

| Thành phần | Công nghệ |
|---|---|
| Frontend | Next.js (React) + TypeScript |
| Backend | Java 21 + Spring Boot (Maven) |
| Database | PostgreSQL + Flyway (migration) |
| Triển khai | Docker Compose + Nginx + HTTPS |

## Cấu trúc repository (Monorepo)

```
shopsphere/
├── backend/            # Spring Boot Modular Monolith
├── frontend/           # Next.js + TypeScript
├── infrastructure/
│   ├── docker/         # Docker Compose, Dockerfile
│   └── nginx/          # Cấu hình reverse proxy, HTTPS
├── docs/
│   ├── architecture/   # C4, ERD, thiết kế kiến trúc
│   ├── adr/            # Architecture Decision Records
│   ├── domain/         # DDD, bounded context, domain model
│   └── api/            # API contract, OpenAPI
├── .gitignore
├── .editorconfig
├── .env.example
└── README.md
```

| Thư mục | Trách nhiệm |
|---|---|
| `backend/` | Spring Boot Modular Monolith |
| `frontend/` | Next.js + TypeScript |
| `infrastructure/` | Docker, Nginx và cấu hình triển khai |
| `docs/architecture/` | C4, ERD, Architecture Design |
| `docs/adr/` | Architecture Decision Records |
| `docs/domain/` | DDD, Bounded Context, Domain Model |
| `docs/api/` | API Contracts, OpenAPI |

## Vì sao dùng Monorepo?

1. Dễ quản lý phiên bản giữa frontend và backend.
2. Một Pull Request có thể chứa thay đổi đồng bộ ở nhiều thành phần.
3. CI/CD quản lý tập trung.
4. Phù hợp với Modular Monolith ở giai đoạn đầu.
5. Khi chuyển sang Microservices, vẫn có thể giữ Monorepo hoặc tách repository tùy nhu cầu.

## Bắt đầu

### Yêu cầu

- JDK 21
- Node.js (LTS) và npm
- Docker và Docker Compose
- Git

### Cấu hình môi trường

```bash
cp .env.example .env
```

Mở `.env` và thay các giá trị `CHANGE_ME_LOCAL_ONLY` (mật khẩu database, `JWT_SECRET`).
File `.env` đã bị `.gitignore` chặn; **không bao giờ commit `.env`** và không dùng
giá trị placeholder ở production.

### Chạy hệ thống

*Sẽ bổ sung khi `backend/`, `frontend/` và `infrastructure/` được dựng xong*
(lệnh chạy backend, frontend và `docker compose up`).

## Quy ước

- **Định dạng:** `.editorconfig` quy định LF, UTF-8, thụt lề 4 dấu cách (mặc định, Java)
  và 2 dấu cách cho YAML, JSON, TypeScript, JavaScript. Cần bật EditorConfig trong IDE
  (VS Code: extension "EditorConfig for VS Code").
- **Bí mật:** chỉ commit `.env.example` với giá trị giữ chỗ, không commit khóa hay mật khẩu thật.
- **Quyết định kiến trúc:** ghi lại trong `docs/adr/`.

## Lộ trình

1. Khởi tạo repository và các file cấu hình gốc *(đang làm)*
2. Dựng khung `backend/` (Modular Monolith) và `frontend/`
3. Các module MVP: định danh, danh mục sản phẩm, giỏ hàng, đơn hàng, tồn kho, thanh toán
4. Docker Compose, Nginx và HTTPS
5. Tách dần các module thành microservices

*Phạm vi MVP và danh sách module vẫn đang được chốt.*
