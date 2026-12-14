# Architecture — overview (backend)

Source of truth for how `backend/` is built.

- **Shape:** **Modular Monolith** — ONE Spring Boot application (`backend/`), split into modules by bounded context. Deployed as a single unit now; each module is written so it can be extracted into its own microservice later.
- **Modules (MVP, one package each under `com.shopsphere/<module>/`):** `identity`, `catalog`, `cart`, `order`, `inventory`, `payment`. Only `common/` is shared infrastructure (error handling, security config, base types).
- **Inside a module:** `controller` → `service` → `repository`, plus `domain`, `dto`. Controllers do HTTP and validation only; business logic lives in services; repositories (Spring Data JPA) own persistence.
- **Module boundaries (the rule that makes later extraction possible):**
  - A module may call another **only through that module's public API** (an interface in its `api` package, plus DTOs/events). Never import another module's `domain`, `repository` or `service` classes.
  - **No cross-module foreign keys, no cross-module JPA relations, no cross-module joins.** Reference another module's data by ID only.
  - Cross-module reactions that don't need an immediate answer use in-process **domain events** (Spring `ApplicationEventPublisher`), so they can become messages when a module is split out.
  - **Only a module's `api` package is public.** DTOs and events shared across modules live in `api`; a module's own `dto` package is internal. Enforced by an ArchUnit test (`ModuleBoundaryTest`) that fails the build on a violation.
- **Data:** one PostgreSQL database. **One schema per module** (`identity`, `catalog`, …) so tables are already partitioned by owner. The order module's schema is `orders` (the Java package stays `com.shopsphere.order`), because `order` is a reserved SQL word. Schema changes go through **Flyway** (`src/main/resources/db/migration/`, `V<n>__<description>.sql`), versioned and forward-only. Never edit an applied migration; add a new one. Hibernate `ddl-auto` is `validate`, never `update`.
- **API surface:** JSON over REST under the `/api` prefix. Controllers declare paths **without** `/api`; `ApiPrefixConfig` adds the prefix to every `@RestController`. Request/response bodies are **DTOs** (Java records), never JPA entities. DTOs are the contract; the OpenAPI description lives in `../docs/api/`.
- **Auth:** stateless JWT (Spring Security). Roles: `CUSTOMER`, `ADMIN`. Permissions enforced at the controller boundary with method security.
- **Errors:** a single `@RestControllerAdvice` maps exceptions to a typed error body (`code`, `message`, `details`; `details` is an object, empty by default, field→message for validation errors) and the right HTTP status. Security 401/403 use the same body.
- **Config:** `application.yml` with profiles (`dev`, `test`, `prod`). Secrets come from environment variables listed in the repo-root `.env.example`; never commit secrets. In `prod`, the app must refuse to start if a secret still equals `CHANGE_ME_LOCAL_ONLY`.
- **Machine note (Windows dev box):** `JAVA_HOME` must point at JDK 21 (`C:\Program Files\Java\jdk-21.0.12.1`), and port 8081 may be taken by another process; check both before building or running.
- **Build & run:** `./mvnw verify` builds and runs all tests; `./mvnw spring-boot:run` starts the service on `:8081`; `GET /actuator/health` is the smoke endpoint.
- **Future (not now):** splitting modules into microservices, an API gateway, and a message broker are later phases. Do not build them ahead of a ticket.

*Last updated: 2026-12-12 — keep this stamp current in the same edit that changes content.*
