# API design doc template

Written by **each owning sub-agent** for **its own surface** when a feature ticket is done.
Saved at `docs/backlog-NNNN-slug/api-design-<surface>.md` (e.g. `api-design-api.md`, `api-design-app.md`).
It is the **contract of record** — consumers build against it, so it must match the shipped code exactly. Diagrams are **Mermaid**.

**Required** for `java-api`.
**Client surface** (`app`): write it only if the feature introduces a new interface; otherwise note `API design: N/A — consumes <doc path>` in the use-case doc.

Two tiers (the ticket's `Doc tier:`): **Light** = sections marked ●. **Full** = everything that applies.

````markdown
# API design — <feature title> (<surface>)

**Ticket:** [backlog/NNNN-slug.md](../../backlog/NNNN-slug.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Light | Full · **Date:** YYYY-MM-DD
**Compatibility:** new | backward-compatible change | BREAKING (needs Owner sign-off recorded in the ticket)

## ● Overview
<what this API does; which use cases it serves: UC-1, UC-2>

## ● Endpoints / operations

### `<METHOD> <path>`  (or message / function signature)
- **Purpose:** …
- **Auth / permissions:** <who may call>
- **Request:** path/query params (type, required?, constraints) · body (schema or example)
- **Response:** `200` body schema/example · errors: `<status>` `<code>` — <when>
- **Idempotency / side effects:** … · **Rate limit / pagination / ordering:** …

## ● Sequence diagram — one per main flow
```mermaid
sequenceDiagram
  actor U as User
  participant C as Client
  participant A as API
  participant D as DB
  U->>C: action
  C->>A: POST /things
  A->>D: insert
  D-->>A: ok
  A-->>C: 201 {id}
  Note over A,C: error path: 422 when validation fails
```

## ● Data model
<tables / entities / types touched; migration name; constraints & indexes>
(Full tier, when schema changes — add an `erDiagram`.)

## ● Error model
<error codes and shapes shared across the operations>

## Third-party integrations (omit the section, or write `N/A`, if none)
One block per provider.

### <Provider> — <purpose: payments, email, OAuth…>
| Item | Detail |
|---|---|
| Docs / API version | <link · pinned version> |
| Auth & secrets | <method · where the secret lives · rotation> |
| Calls used | <only the endpoints/SDK methods actually used> |
| Data mapping | <our field ↔ their field · types · formats> |
| Timeout / retry / idempotency | <exact values · policy when they are down> |
| Limits | <rate limit · quota · payload size> |
| Webhooks / callbacks | <URL · signature verification · duplicate & out-of-order handling> |
| Failure handling & fallback | <their errors → our behavior → what the user sees> |
| Test setup | <sandbox · test accounts · how mocked in tests> |
| Cost & compliance | <per-call cost · personal data sent · data residency> |

```mermaid
sequenceDiagram
  participant A as Our service
  participant P as Provider
  A->>P: request (timeout 5s)
  alt success
    P-->>A: 200
  else timeout / 5xx
    A->>A: retry with backoff, then fallback
  end
  P-->>A: webhook (verify signature, dedupe by event id)
```

## ● Traceability — use case → operation → test
| Use case | Operation | Test (`file:line`) | Result |
|---|---|---|---|
| UC-1 | `POST /things` | `src/x.test.ts:42` | pass |

## Compatibility & migration (Full tier, or any BREAKING change)
<what existing consumers must change; versioning; rollout order; feature flag; rollback>

## ● Assumptions & open questions
<anything uncertain — surfaced here, not buried in code>

## ● Verification
<test counts · a real request/response observed against the running service>
````
