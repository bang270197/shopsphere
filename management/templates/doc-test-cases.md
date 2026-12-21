# Test-cases template

Written by the **BA (the PM)** when the ticket is opened — or supplied by the Owner/BA and copied or linked here (never rewritten). Saved at `docs/backlog-NNNN-slug/test-cases.md` (bugs: `docs/bug-NNNN-slug/test-cases.md`).
The `qa` agent tests against this file **and** the use cases. It does not invent BA test cases: if this file is missing on a Feature ticket, QA reports `BLOCKED`. QA's own extra cases are reported separately as `QA-NN`.

````markdown
# Test cases — <feature or bug title>

**Ticket:** [backlog/NNNN-slug.md](../../backlog/NNNN-slug.md) · **Source:** BA | Owner | <external link> · **Date:** YYYY-MM-DD

## Scope
<one line: what these cases cover, which surfaces, which environment>

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | UC-1 | Signed in as a test user | 1. Open `/settings` 2. Toggle theme to dark 3. Save | Theme switches to dark; reload keeps dark |
| TC-02 | P1 | UC-1 | Signed in as a test user | 1. Open `/settings` 2. Submit with an invalid value | Inline error shown; nothing is saved |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
<accounts, fixtures, seed data — test data only, never real credentials>

## Out of scope
<what is deliberately not tested>
````
