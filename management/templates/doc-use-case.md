# Use-case doc template

Written by the **doc lead** sub-agent (named in the ticket) **when a feature ticket is done**.
Saved at `docs/backlog-NNNN-slug/use-case.md` — one per ticket, shared by every surface the ticket touches.
Describe what was **actually built**, from the final code. Diagrams are **Mermaid** (text, diffable, renders on GitHub).

Two tiers — the ticket's `Doc tier:` says which. **Light** = sections marked ● only. **Full** = everything that applies.

````markdown
# Use cases — <feature title>

**Ticket:** [backlog/NNNN-slug.md](../../backlog/NNNN-slug.md) · **Surfaces:** <api, app…> · **Tier:** Light | Full · **Date:** YYYY-MM-DD

## ● Summary
<2–3 sentences: what the feature does and for whom>

## ● Actors
- <actor>: <end user, admin, another service, scheduler, third party>

## ● Use cases

### UC-1 — <verb phrase, e.g. "Update notification settings">
- **Actor:** … · **Preconditions:** … · **Trigger:** …
- **Main flow:** 1. … 2. …
- **Alternative / error flows:** <condition> → <behavior>
- **Postconditions:** <state after success>
- **Business rules:** <validation, limits, permissions>

```mermaid
flowchart TD
  A[Trigger] --> B{Valid input?}
  B -- yes --> C[Do the thing] --> D[Success state]
  B -- no --> E[Show error] --> A
```

### UC-2 — …

## Lifecycle (only if an entity has states — order, session, payment, match)
```mermaid
stateDiagram-v2
  [*] --> Draft
  Draft --> Active: confirm
  Active --> Closed: finish
```

## Non-functional notes (Full tier, when relevant)
Performance expectation · security & permissions · personal data handled · logging/metrics to watch.

## ● Assumptions & open questions
- Assumption: <what was assumed and why>
- Open: <question for the PM/Owner — nothing hidden in code>

## ● Out of scope
<what this feature deliberately does not do>

## Glossary (optional — domain-heavy features)
<term>: <meaning>

## ● Related
- API design: `api-design-<surface>.md` per surface · Ticket · ADR if a decision was made
````
