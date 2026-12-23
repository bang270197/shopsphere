# API design — BaseController và @ApiVersion (java-api)

**Ticket:** [backlog/0029-base-controller.md](../../backlog/0029-base-controller.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Light · **Date:** 2026-12-23
**Compatibility:** **không có endpoint mới và KHÔNG đổi hợp đồng HTTP** (đường dẫn, request, response, status, mã lỗi, quyền, schema DB). Mọi endpoint hiện có vẫn ở `/api/v1`. Quyết định: ADR 0016, ADR 0017.

## Endpoints
Không có endpoint mới. `POST /api/v1/auth/register` giữ nguyên hợp đồng của [ticket 0028](../backlog-0028-identity-register-api/api-design-java-api.md).

## Thành phần nội bộ (hợp đồng cho lập trình viên)
| Thành phần | Mô tả |
|---|---|
| `common/api/BaseController` (abstract) | `protected success(T)` = 200, `created(T)` = 201, `successNoData()` = 200 không có khóa `data`; thời gian từ `Clock` qua `ApiResponseFactory`. Nhận factory bằng setter `@Autowired` (ngoại lệ có chủ đích với quy tắc chỉ-tiêm-qua-constructor). |
| `common/api/@ApiVersion(int)` | Trên lớp controller; không có = 1. `ApiVersion.SUPPORTED_VERSIONS` (hiện `{1}`) là hằng số duy nhất. |
| `common/config/ApiPrefixConfig` | Đăng ký một tiền tố `/api/v<n>` cho mỗi phiên bản hỗ trợ, chọn `@RestController` theo `@ApiVersion`. `/actuator/**` không đổi. |
| `common/config/SupportedApiVersions` | Record bean tùy chọn để thay danh sách phiên bản; production không khai báo, chỉ test dùng. |
| `SecurityConfig` | Không đổi hành vi (chỉ `POST /api/v1/auth/register` mở); thêm chú thích cách mở tường minh phiên bản mới. |

## Sequence (dựng response)
```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthController (extends BaseController)
    participant S as AuthRegistrationService
    participant F as ApiResponseFactory
    C->>A: POST /api/v1/auth/register
    A->>S: register(request, client)
    S-->>A: RegisterResponse
    A->>F: created(data) -> success(data)
    F-->>A: ApiResponse (timestamp từ Clock)
    A-->>C: 201 {success, data, timestamp}
```

## Hành vi quan sát được (đường dẫn ngoài hợp đồng)
- Đường dẫn của phiên bản này không có ở phiên bản kia (test có v1 + v2): `404 NOT_FOUND` đúng dạng bao.
- Phiên bản chưa hỗ trợ (`/api/v2/**` ở production, `/api/v3/**` trong test): `401 UNAUTHORIZED` đúng dạng bao (chuỗi bảo mật `denyAll`). Đường dẫn không có tiền tố: `401`.

## Traceability
| Yêu cầu | Test |
|---|---|
| 3 method của `BaseController` (status, bao, không có `data`, Clock) | `BaseControllerTest` (4) |
| Mọi `@RestController` kế thừa `BaseController`; `@ApiVersion` ngoài danh sách làm build đỏ | `ControllerRulesTest` (4, kèm lớp mẫu vi phạm trong `architecture/fixture`) |
| v1 + v2 chạy cạnh nhau, v1 không bị ảnh hưởng, 404/401 đúng bao | `ApiVersionRoutingTest` (6) |
| Hợp đồng đăng ký không đổi | `RegisterApiIntegrationTest` (không sửa), curl thật 201/409/400 |

## Assumptions & open questions
- Header `Deprecation`/`Sunset` làm khi có v2 đầu tiên (ngoài phạm vi).
- Đường dẫn `/api/v2/**` ở production hiện trả 401 (denyAll) chứ không phải 404 vì `SecurityConfig` chặn trước.
