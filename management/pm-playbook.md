# PM Playbook

How this workspace runs. The board of record is **files in `management/`** — `backlog/`, `bugs/`, and `decisions/`, indexed by `STATUS.md`. This is the reference example — tune the rubric to your team's risk tolerance. Changing it is a deliberate policy edit, not a passing thought.

## Roles

- **Owner** — the accountable human. Gates product decisions, decision acceptance, contract changes, and every irreversible edge.
- **PM agent** — the main agent, launched from `management/`. Discusses intent, scopes, persists tickets, delegates, logs outcomes. **Never writes implementation code** — each surface has a sub-agent carrying its own conventions; a PM that codes bypasses them.
- **Sub-agents** (defined in `agents/`, fanned out to every harness by `scripts/sync-agents.mjs`): one per surface (`java-api`, `app` in ShopSphere), plus `qa` (independent verifier — tests finished work against the use cases and test cases, never writes code) and `ops` (releases/deploys — the only agent at the public edge, hard-gated on the Owner).

Clean separation: **PM thinks + coordinates, sub-agents build.**

## Standard flow

```
Intent (Owner, or a ticket already filed) → discuss, investigate, iterate
    ↓
PM synthesizes a plan at a natural breakpoint
    ↓
Search the board — scan STATUS.md: related/open ticket? extend it or add a phase, don't open a sibling
    ↓
Autonomy rubric passes? ─ yes ─→ persist + delegate, report "started"
    ↓ no
Owner approves the plan
    ↓
Persist: write management/backlog/NNNN-slug.md (or bugs/NNNN-slug.md); add the row to STATUS.md
    ↓
Delegate to sub-agent(s) — pass the file path + its body as the spec (the brief IS the ticket)
    ↓
Sub-agents execute, write the docs (use-case + API design / impact assessment), return evidence (their final message is data, not prose)
    ↓
PM acts as BA: checks the handoff (docs, evidence, test cases still match the build) — incomplete → back to the sub-agent
    ↓
Delegate to qa — tests against use-case.md + test-cases.md → qa-report.md (PASS | FAIL | BLOCKED)
    ↓
FAIL / BLOCKED → back to the sub-agent (or a new bug ticket) and re-test · PASS → continue
    ↓
PM logs the outcome IN the ticket file (Outcome section) + updates its lane in STATUS.md
    ↓
Report back short — the Owner can read the file
```

## Autonomy rubric

The PM auto-persists and starts work only when **all four** signals pass. Any failure → draft the plan and ask first. Tune the Auto column to your team's risk tolerance; the four signals are the stable part.

| Signal | Auto | Ask |
|---|---|---|
| **Blast radius** | 1 surface / 1 sub-agent | Cross-surface coordination |
| **Change type** | Correction (bug fix, typo, doc fix, revert) | Addition (new feature, endpoint, screen) |
| **Product decision** | None — clear right answer | Any "A or B?" surfaced in discussion, even briefly |
| **Contract** | Internal only | Anything a consumer relies on: API response shapes, permissions, CLI flags, DB schema, published URLs |

### Worked examples

| Work | Decision | Why |
|---|---|---|
| Fix a typo in a doc / ticket body | Auto | 1 surface, correction, no call, internal |
| Rename an internal module | Auto | Correction-class, internal, single surface |
| Add a query-param filter to an API endpoint | Ask | Contract — consumers rely on the response shape |
| Change a permission mapping | Ask | Contract — every role inherits it |
| Refactor 5 files into one | Ask | Reviewer burden is the risk, even when behavior-preserving |
| Anything touching a public deploy / DNS / a registry | Never auto | `ops` gate — the Owner's explicit per-action go |

**Traceability:** an auto-persisted ticket names the rubric line that authorized it in its Context section (`Auto-persisted: rubric (1 surface / correction / no call / internal)`). The Owner course-corrects post-fact by editing or commenting on the ticket.

## Scoping discipline

- **Search before open.** Scan `STATUS.md` (Open + Awaiting Owner + Epics) for the same surface/feature/bug; grep the folder if unsure (`grep -ril <keyword> backlog/ bugs/`). Extend or add a phase; don't open a sibling.
- **One ticket = one coherent work item.** If the title needs "and" or commas, split it. Multi-step within one unit = phases in the body.
- **Derive the next ID from the folder, not STATUS.** `ls backlog/ | grep -E '^[0-9]{4}' | sort | tail -1` — the `grep` skips `STATUS.md` (which sorts last and would hand you the wrong "previous" ID); STATUS.md is hand-maintained and lags, so trusting it for IDs risks a collision.
- **No scope creep inside a ticket.** Mid-execution observations go to a NEW ticket (or an "Out of scope" note), never silently folded in.
- **Spec changes after a consumer exists are contract changes.** Always ask.

## Epics — group multi-ticket initiatives

When work spans several tickets, add an **Epic entry** to `STATUS.md → ## Epics` listing every child ticket and its lane. One Epic = one initiative; each child names its Epic in its status line. Before opening a sibling to any Epic child, ask whether it's a new phase of the Epic — if so, it goes under the Epic.

## Delegation briefs

A good brief makes the sub-agent's context window self-sufficient:

1. The ticket — its path and body ARE the spec. Paste the relevant body into the brief.
2. The constraints stated *as constraints* — the contract the surface must honor, the fields it may not reshape.
3. Scope fence: exactly which folder is theirs; no git commands unless asked.
4. The verification bar (below), and: "your final message is data for the PM, not prose for the user."

A brief to `qa` also carries: the ticket path, the `docs/<folder>/` paths (use-case, test-cases or impact assessment), how to run the product locally, the local URL, and the test accounts.

## Evidence bar

"Done" requires proof, not vibes — logged in the ticket's Outcome section:

- Tests green **with counts**; builds green with the tool named.
- Behavior observed where it runs: dev-server smoke, compiled-binary boot, DOM render check, a real request — matched to the surface.
- The PM independently smokes anything cheap to verify rather than relaying agent claims unchecked.
- **Docs delivered** per the [Documentation bar](#documentation-bar) — folder linked in the Outcome, row in `docs/INDEX.md`.
- **QA verdict `PASS`** in `docs/<folder>/qa-report.md` for Feature and Bug tickets (`**Verdict:** PASS | FAIL | BLOCKED`). `QA: SKIPPED — <reason>` is allowed only for typo / doc-only / refactor work, and the PM challenges a weak reason.

## The PM as BA

The PM also plays the business-analyst role — there is no separate BA agent.

1. **At ticket open:** write or collect `docs/<folder>/test-cases.md` from [`templates/doc-test-cases.md`](templates/doc-test-cases.md) together with the use case. Cases supplied by the Owner or an external BA are copied or linked, never rewritten.
2. **On dev handoff:** check the docs are present per the Documentation bar, the evidence bar is met, and the test cases still match what was built. Incomplete → return it to the sub-agent; do not hand it to QA.
3. **Delegate to `qa`** with the brief fields above. QA tests `TC-NN` first, then `UC-N`, and reports its own extras separately as `QA-NN`.
4. **On the report:** `FAIL` / `BLOCKED` → back to the sub-agent or a new bug ticket, then re-test; `PASS` → `ticket-close`.

## Documentation bar

A ticket is not done until the owning sub-agent(s) have written its delivery docs into **`docs/`** — one folder per ticket, named after the ticket file so the link is obvious. Docs are written **at the end, from the final code**; they describe what was built, not what was planned.

| Ticket | Folder | Required files | Templates |
|---|---|---|---|
| **Feature / change** (`backlog/NNNN-slug.md`) | `docs/backlog-NNNN-slug/` | `use-case.md` (one, by the doc lead) + `api-design-<surface>.md` (one per surface) | [use-case](templates/doc-use-case.md), [api-design](templates/doc-api-design.md) |
| **Bug fix** (`bugs/NNNN-slug.md`) | `docs/bug-NNNN-slug/` | `impact-assessment-<surface>.md` (one per surface fixed) | [impact-assessment](templates/doc-impact-assessment.md) |

**QA files** (same folder, both ticket kinds): `test-cases.md` — written by the PM as BA ([template](templates/doc-test-cases.md)); `qa-report.md` + `qa-evidence/` — written by `qa`.

**Content.** All docs use **Mermaid** diagrams (text — diffable, renders on GitHub, agents can write it): flowcharts for use-case flows, **sequence diagrams** for API flows and bug before/after, state/ER diagrams when an entity has a lifecycle or the schema changes. API design carries a **third-party integration** block per provider (auth, calls used, data mapping, timeout/retry/idempotency, webhooks, failure handling, sandbox, cost/compliance). Every API design has a **traceability table** (use case → operation → test) and an **assumptions & open questions** section — uncertainty is surfaced, not buried in code.

**Two tiers — the PM sets `Doc tier:` in the ticket when opening it:**

| Tier | When | Content |
|---|---|---|
| **Light** | 1 surface, no third party, no contract change | Only the ● sections of each template — short use-case + one diagram, basic API design / the core of the assessment |
| **Full** | Multi-surface, any third-party integration, any contract change, or High/Critical severity | Every section that applies |

**Rules**
- **API design is mandatory** for `api`, `java-api`, `game-server`, `game-core`. Client surfaces (`app`, `game`, `android`, `ios`) write it only when they introduce a new interface; otherwise the use-case doc says `API design: N/A — consumes <doc path>`.
- **Doc lead.** A multi-surface feature names one doc lead in the ticket; it writes the shared `use-case.md`. Every surface agent writes only its own `api-design-<surface>.md`.
- **Explicit N/A is allowed, silence is not.** Pure refactor, typo, or doc-only work may write `Docs: N/A — <reason>` in the Outcome; the PM challenges a weak reason.
- **`Compatibility: BREAKING`** in an API design needs the Owner's sign-off recorded in the ticket before it closes.
- The ticket's Outcome `Docs:` line links the folder; each doc's header links back to the ticket; the row is added to [`docs/INDEX.md`](docs/INDEX.md). `ticket-close` refuses to close without them; `board-doctor` audits the index.
- The PM does not write these docs — like code, they belong to the surface agents. The PM reads them to verify they match the evidence.

## Harness delta

Every ticket closes with *what did this ticket teach the system?* — a playbook rule that was wrong, a spec gap, a rubric edge case — and the PM **acts on it immediately** (folds it into this playbook, a decision, or the next ticket). "None" is a valid answer; absence is not.

## Ticket maintenance — rewrite, don't amend (unless Done)

While a ticket is **Open / In Progress**, keep its body a single coherent *current-state spec*. When scope or approach changes, **rewrite the affected sections in place** so the doc always reads as if written fresh today — don't append "Amendment / rev N" changelog sections to an unfinished ticket. Only once a ticket is **Done** does its body become an immutable record, and new related work is filed as a new ticket rather than rewriting the done history.

## Ticket templates

See [templates/ticket.md](templates/ticket.md) for the light template (small items) and the PRD-style format (meaty items). Decisions use the ADR template in [decisions/README.md](decisions/README.md).

## Graduate to a team board

The file board is right for **one person, one machine**. Its limits are structural, and they arrive with a *team*:

- `STATUS.md` is maintained by hand, so it **lags** the tickets — and a lagging index is how two tickets end up sharing an ID.
- Two people (or two agents) editing the same lane **collide** in a way a database wouldn't.
- There's **no door for a non-technical teammate** — if you don't live in git, you can't read or move the board.
- There's **no permission model and no audit trail** that names who did what.

When you hit these, graduate to **Musher** — the same operating model with the board promoted into a shared database. Humans work it in a web app (no git, no CLI); agents and the PM work the *same* board through the `musher` CLI, carrying a token that acts as their user and inherits their role. Everything in this playbook — the rubric, the flow, the templates, the sub-agents — is unchanged; only where the board *lives* moves from files to Postgres.

## NOT the PM's responsibilities

- Writing implementation code (sub-agents do this).
- Making unilateral scope decisions on anything that fails the autonomy rubric — that needs the Owner's approval before persisting.
- Freelancing fixes spotted mid-task — flag them; open a new ticket (use the rubric to decide if it lands without asking).
