# ShopSphere backend

Spring Boot 3.5 (Java 21) **modular monolith**. Architecture and rules: [documents/architecture/01-overview.md](documents/architecture/01-overview.md).

## Prerequisites
- JDK 21 (`JAVA_HOME` must point at it)
- Docker (integration tests use Testcontainers; local runs need a PostgreSQL)

## Build and test
```bash
./mvnw verify
```
Runs unit tests, the module-boundary test (ArchUnit) and the Testcontainers integration test (starts a throwaway `postgres:16-alpine`).

## Run locally
1. Start PostgreSQL matching `../.env.example` (database/user `shopsphere`, port 5432 by default), e.g.
   `docker run -d --name shopsphere-pg -e POSTGRES_DB=shopsphere -e POSTGRES_USER=shopsphere -e POSTGRES_PASSWORD=CHANGE_ME_LOCAL_ONLY -p 5432:5432 postgres:16-alpine`
2. Export the variables from your `.env` (the app reads real environment variables, it does not load `.env` itself), or rely on the `dev` defaults.
3. `./mvnw spring-boot:run`
4. `curl http://localhost:8081/actuator/health` returns `{"status":"UP"}`.

Environment variables: `SPRING_PROFILES_ACTIVE` (default `dev`), `SERVER_PORT`, `SPRING_DATASOURCE_URL|USERNAME|PASSWORD` (fall back to `POSTGRES_HOST|PORT|DB|USER|PASSWORD`), `JWT_SECRET`, `JWT_EXPIRATION_MINUTES`, `CORS_ALLOWED_ORIGINS`.

## Profiles
- `dev` (default): placeholder secrets tolerated.
- `test`: used by tests; datasource comes from Testcontainers.
- `prod`: **refuses to start** if `JWT_SECRET` or `SPRING_DATASOURCE_PASSWORD` is missing or equals `CHANGE_ME_LOCAL_ONLY`.

## Conventions worth knowing
- Controllers declare paths **without** `/api`; every `@RestController` is served under `/api` automatically.
- Everything except `/actuator/health` is denied until a feature ticket adds authentication.
- Errors always use `{ "code", "message", "details" }`; throw `ApiException` subclasses from services.
- Cross-module use goes only through a module's `api` package (enforced by `ModuleBoundaryTest`).
- Flyway: `src/main/resources/db/migration`. The order module's schema is named `orders` (`order` is a reserved SQL word); the Java package stays `com.shopsphere.order`.
