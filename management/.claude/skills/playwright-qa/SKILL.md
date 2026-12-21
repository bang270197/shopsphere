---
name: playwright-qa
description: Use when verifying a web surface (`app`) in a real browser against a ticket's use cases and test cases. Runs Playwright from a scratch workspace against a local build only, saves screenshots and traces as evidence, and writes nothing into the surface. Black-box, local-only.
---

# playwright-qa — browser evidence from a real run, nothing written into the surface

"It rendered" is not evidence unless a real browser did it against a real build. This skill makes the browser run repeatable, local-only, and free of side effects on the surface under test.

## Procedure

1. **Refuse non-local targets.** The base URL must be `localhost`, `127.0.0.1`, or a LAN dev host the ticket names. Anything that looks like production → **stop and report `BLOCKED`** with the URL. Never test production.
2. **Scratch workspace.** `WORK=$(mktemp -d) && cd "$WORK" && npm init -y && npm i playwright && npx playwright install chromium`. **Never install into, or write scripts under, `../projects/*`.** This needs **network access** (and write access to the scratch dir): under a sandboxed harness (e.g. Codex `workspace-write`), either grant network to the `qa` profile or pre-install Playwright and its browsers. If install fails → report `BLOCKED` with the exact error; do not fake a PASS.
3. **Start the surface** with the commands in `../projects/<surface>/documents/` or its README. Running its documented install/start commands is allowed (dependencies and build output only; never edit source). Wait until the URL responds. Record how it was started (command, port). Port busy or build fails → `BLOCKED` with the error.
4. **One script per `TC-NN` / `UC-N`.** Navigate, act with role/label/text locators, assert the case's expected result, and **always save a screenshot**; record a trace (`context.tracing`) for any failure. Canvas surfaces (`game`): assert through a screenshot plus any exposed DOM/HUD text, and state in the report that canvas internals were not inspected.
5. **Flaky rule.** Retry a failed step **once**; record both outcomes. Different outcomes → report `FAIL (flaky)`, never PASS.
6. **Evidence** goes to `docs/<ticket folder>/qa-evidence/` (named by case ID). Screenshots are committed; trace archives (`*.zip`) are not — they stay local (gitignored) and the report references them by path. Traces and captures can hold session tokens: redact `Authorization` headers and cookie values in anything recorded. Use only the test accounts the ticket provides; no real credentials or personal data in screenshots or traces — if one slipped in, delete it and redo the run.
7. **Clean up.** Stop the dev server; delete `$WORK`.

## Report back

Per case: `TC-NN | UC-N | QA-NN` → `PASS | FAIL | BLOCKED`, the evidence file path, and for a FAIL the exact steps, expected vs. actual. List anything you could not verify.
