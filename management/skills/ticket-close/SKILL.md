---
name: ticket-close
description: Use when finishing a ticket. Enforces the evidence bar (tests/build with counts, observed behavior) and the documentation bar (use-case + API design for features, impact assessment for bug fixes), fills the Outcome section, requires an explicit harness-delta, and moves the lane in STATUS.md. Refuses to close on vibes.
---

# ticket-close — close a ticket with proof, not vibes

"Done" requires evidence logged in the ticket. This skill will **refuse to close** a ticket whose evidence bar isn't met, and it forces the one step everyone forgets: the harness delta.

## Procedure

1. **Check the evidence bar** (pm-playbook → "Evidence bar"). To close, the sub-agent's report must include:
   - Tests green **with counts**, or build green **with the tool named**.
   - Behavior **observed where it runs** — dev-server smoke, compiled-binary boot, DOM render, a real request — matched to the surface.
   - If any is missing → **do not close.** State exactly what's missing and leave the ticket In Progress. Cheap-to-verify claims: the PM re-smokes them independently rather than relaying the agent's word.
2. **Check the documentation bar** (pm-playbook → "Documentation bar"). In `docs/`:
   - **Feature ticket** → `docs/backlog-NNNN-slug/` has `use-case.md` **and** an `api-design-<surface>.md` for every surface that owes one (a client surface that adds no interface may instead have `API design: N/A — consumes <path>` in the use-case doc).
   - **Bug ticket** → `docs/bug-NNNN-slug/` has `impact-assessment-<surface>.md` for every surface fixed.
   - Open each file and check: it follows the ticket's **`Doc tier:`** (Light = ● sections; Full = all that apply); **Mermaid diagrams are present** (flowchart per use case, sequence diagram per main API flow / bug before-after; third-party block with its own sequence diagram if an integration exists); the **traceability table** names real tests; **assumptions & open questions** are filled (or explicitly "none"); and endpoints/fields **match the tested behavior**. The header links back to the ticket; the row is in `docs/INDEX.md`.
   - `Docs: N/A — <reason>` is acceptable only for refactor/typo/doc-only work with a real reason.
   - `Compatibility: BREAKING` with no Owner sign-off in the ticket → **do not close**; move to Awaiting Owner.
   - Missing, thin, or mismatched docs → **do not close.** State exactly what's missing and leave the ticket In Progress.
3. **QA gate.** Open `docs/<folder>/qa-report.md` and require the header line `**Verdict:** PASS`.
   - `FAIL`, `BLOCKED`, or no report → **do not close.** State which, and leave the ticket In Progress (a FAIL goes back to the owning sub-agent or becomes a bug ticket, then QA re-tests).
   - `QA: SKIPPED — <reason>` is accepted only for typo / doc-only / refactor work with a real reason.
4. **Fill the Outcome section** of the ticket file:
   - `Files changed:` `<path:line>`
   - `Verified via:` build / tests-with-counts / manual smoke
   - `Evidence:` what actually proved it works
   - `Docs:` the `docs/…` folder (or the explicit N/A reason)
   - `QA:` verdict + counts + the `qa-report.md` path (or `SKIPPED — <reason>`)
5. **Write the harness delta — mandatory.** Answer *"what did this ticket teach the system?"* — a playbook rule that was wrong, a spec gap, a rubric edge case. Then **act on it now**: fold it into the playbook, a decision, or a new ticket. `"None"` is a valid answer, but it must be written explicitly — absence is not an answer.
6. **Move the lane in `STATUS.md`:**
   - Fully done and needs nothing from the Owner → **Closed**.
   - Built/decided but needs the Owner's commit / deploy / review / decision → **Awaiting Owner** (this is *not* an open-work lane).
7. **Freeze the body.** Once a ticket is Done its body is an immutable record. New related work is a **new ticket** (run `ticket-new`), not an edit to the closed history.

## Report back

The lane it moved to, the evidence that cleared the bar (with counts), the QA verdict, and the harness delta — including what you folded it into.
