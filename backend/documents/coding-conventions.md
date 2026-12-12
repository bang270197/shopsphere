# Coding conventions

*Example stub. State the real rules; the agent treats these as law and stops on conflict.*

- **Naming:** `PascalCase` classes, `camelCase` methods/fields, `UPPER_SNAKE_CASE` constants, lowercase packages. Suffix by role: `TodoController`, `TodoService`, `TodoRepository`, `TodoRequest` / `TodoResponse` (DTOs).
- **Injection:** constructor injection only (no field `@Autowired`); dependencies are `final`.
- **DTOs vs entities:** never expose JPA entities from controllers. Map to DTO records at the service boundary.
- **Validation:** Bean Validation annotations (`@Valid`, `@NotBlank`, ...) on request DTOs; validate at the boundary, trust inside.
- **Errors:** fail loudly at the boundary; never swallow exceptions or catch `Exception` broadly. Throw domain exceptions; the `@RestControllerAdvice` turns them into typed error responses, not bare strings.
- **Transactions:** `@Transactional` on service methods, not controllers or repositories; read-only where possible.
- **Database:** every schema change is a new Flyway migration. No `ddl-auto=update`. Index foreign keys.
- **Nullability:** prefer `Optional` for "may be absent" return values; never return `null` collections.
- **Tests:** every behavior change ships with a test; report counts. Unit tests (JUnit 5 + Mockito) for services; `@WebMvcTest` for controllers; Testcontainers (Postgres) for repository and integration tests. No merge on red.
- **Comments:** explain *why*, not *what*. Don't narrate ticket history in source.
- **Contracts:** REST response shapes (DTOs), status codes, permissions, and DB schema are contracts — changing them is a PM-gated decision, not a local edit.
