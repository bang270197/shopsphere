# Impact assessment template

Written by **the fixing sub-agent, per surface** when a bug-fix ticket is done.
Saved at `docs/bug-NNNN-slug/impact-assessment-<surface>.md`. It answers: *how bad was it, and what could this fix break?*
Diagrams are **Mermaid**.

Two tiers (the ticket's `Doc tier:`): **Light** = sections marked ●. **Full** = everything that applies.

````markdown
# Impact assessment — <bug title> (<surface>)

**Ticket:** [bugs/NNNN-slug.md](../../bugs/NNNN-slug.md) · **Tier:** Light | Full · **Date:** YYYY-MM-DD
**Severity:** Low | Medium | High | Critical · **Fix risk:** Low | Medium | High

## ● 1. The defect
- **Symptom:** <what users/consumers saw>
- **Root cause:** <the actual cause, `file:line` — not the symptom>
- **Trigger conditions:** <when it happens; when it does not>
- **Why tests didn't catch it:** <the gap> → **test added:** `file:line`

```mermaid
sequenceDiagram
  participant C as Caller
  participant S as Service
  C->>S: request
  Note over S: ✗ BEFORE: <what went wrong, at which step>
  S-->>C: wrong result
  Note over S: ✓ AFTER: <corrected behavior>
```

## ● 2. Impact of the bug (before the fix)
- **Who/what was affected:** <users, roles, services, surfaces>
- **Data impact:** <corrupted/lost/inconsistent data; records needing repair — how found, how many>
- **Duration & scale:** <since when · how often>
- **Workaround that existed:** …
- *(Full)* **Timeline:** introduced <commit/release/date> → detected <when, how> → fixed <when>

## ● 3. Impact of the fix (what it changes)
- **Files / modules changed:** `<path:line>`
- **Behavior visible to consumers:** <response shape, status, ordering, defaults — or "none">
- **Contract touched?** yes → <which; Owner sign-off recorded in the ticket> · no
- **Other surfaces affected:** <api ↔ app ↔ mobile…, or "none">
- **Data / migration impact:** <schema change, backfill, irreversible step — or "none">

## ● 4. Regression risk
```mermaid
flowchart LR
  F[Changed code] --> A[Caller A]
  F --> B[Caller B]
  B --> C[Downstream feature]
```
- **Areas that could break:** <code paths sharing the changed code>
- **Tests covering them:** `<file:line>` · counts
- **Not covered:** <honest list>

## ● 5. Rollout & rollback
- **Deploy notes:** <order, flags, migrations> · **Rollback:** <exact steps; safe once new data is written?>
- **Post-fix checks:** <what to watch / smoke after release>

## ● 6. Follow-ups
<same-class defects found elsewhere → new tickets; never folded silently into this fix>
````
