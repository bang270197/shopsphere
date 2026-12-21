# ADR 0003: Modular Monolith first, microservices later

**Status:** Accepted
**Date:** 2026-12-12
**Owner:** <the Owner>

## Context

The Owner wants a storefront with a microservice backend, and also described `backend/` as a "Spring Boot Modular Monolith" for the early phase. The goals are learning and a working product; gateway, service discovery, inter-service calls and distributed data consistency would dominate the effort before any business feature exists.

## Decision

Phase 1 backend is **one Spring Boot application split into modules by bounded context** (`identity`, `catalog`, `cart`, `order`, `inventory`, `payment`). Microservices come in a later phase by extracting modules one at a time.

To keep extraction cheap, module boundaries are enforced from day one (see `backend/documents/architecture/01-overview.md`): public API only between modules, no cross-module foreign keys or JPA relations, one Postgres schema per module, in-process domain events for cross-module reactions, and a build-failing boundary test.

## Alternatives considered

- **Microservices from day one:** the real target, but front-loads gateway, per-service databases, messaging and consistency problems; slows every early feature.
- **Plain layered monolith with no module rules:** fastest start, but couples everything and makes the later split a rewrite.

## Consequences

- Faster first working storefront, simpler Docker Compose (one backend container).
- Boundary rules must be respected from the first commit, or the later split gets expensive.
- The microservice split, an API gateway and a message broker become explicit future tickets, not part of the skeleton.
