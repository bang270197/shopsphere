# QA report — backlog 0035 `POST /api/v1/auth/captcha` and Login v2.0

**Ticket:** [backlog/0035-identity-captcha-api.md](../../backlog/0035-identity-captcha-api.md) · [ADR 0023](../../decisions/0023-captcha-api-contract.md) · [use-case](use-case.md) · [test-cases](test-cases.md)
**Verdict:** PASS
**Date:** 2026-12-27 · **Verifier:** qa (independent, black-box)
**Environment:** jar built (`mvnw -DskipTests package`) from an rsync copy of `../backend` in the scratchpad (the IDE overwrites `backend/target`), profile `dev`, Postgres 16 (`postgres:16-alpine`) in container `qa35-pg`, `DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock`. Instances: :18035 (explicit `CAPTCHA_HMAC_SECRET`, main), :18037 (`CAPTCHA_MAX_CHALLENGES=3`), :18038 (same jar + QA-only fault-injection hook, see CAP-22/23), :18036 (profile checks, CAP-27). Fake data only (`captcha0x`, `captcb0x`). Containers/processes created by qa were removed afterwards; `java` on :18081 untouched.

**Counts (CAP-01..27):** 27 passed / 0 failed / 0 blocked. QA-01..QA-12: no defect that changes the verdict (3 minor observations, QA-10..12).

## How the CAPTCHA answer was obtained (black-box)
The product exposes no answer. I used the real PNGs: macOS Vision OCR (`ocr.swift`) on the returned image. About 35-40 percent of 6-char guesses are right; a wrong guess is harmless (it just returns `CAPTCHA_INVALID`), so each case that needs a correct answer loops over fresh challenges until the response proves the answer was right (200 / 401 / 423). Where the expected outcome is itself `CAPTCHA_INVALID` (CAP-17, CAP-18) the test is statistical with a positive control, and two answers were additionally read by eye from the PNG (CAP-07). No test hook was used for answers. The only hook used is a fault-injection decorator for CAP-22/23 (see there).

## Builds (CAP-26)
`sh ./mvnw -B clean verify` on a fresh rsync copy, 3 consecutive runs: **1075 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS** each time (1:28, 1:29, 1:28). `db/migration` has exactly V1..V4, `git status` on that folder is clean, Flyway history on the real DB shows 4 versions only, no new migration.

## Results
Evidence in `qa-evidence/` (token, cookie, Set-Cookie redacted; PNG base64 omitted). Scripts live in the scratchpad, not in the repo.

| ID | Status | Evidence | Notes |
|---|---|---|---|
| CAP-01 | PASS | 01 | 200, `data` keys exactly `captchaId,image,expiresIn`, `success:true`, `timestamp` |
| CAP-02 | PASS | 01 | parses as UUID |
| CAP-03 | PASS | 01 | `data:image/png;base64,`, decoded magic `89 50 4E 47 0D 0A 1A 0A`, 6.6 KB; 180x64 (QA-06) |
| CAP-04 | PASS | 01 | `expiresIn` 300 |
| CAP-05 | PASS | 01, 10 | headers `no-store, no-cache, must-revalidate` / `no-cache` / `0`; body has only 3 keys, no query string; log scan clean (CAP-25) |
| CAP-06 | PASS | 01 | 20 calls: 20 distinct ids and 20 distinct images |
| CAP-07 | PASS | 08 | heap dump of the running app: answer (upper/lower) and `id:answer` found 0 times; the raw 32-byte `HMAC-SHA256(secret, id + ":" + answer)` found exactly once per live challenge (formula from api-design confirmed); same answer with another id gives a different HMAC |
| CAP-08 | PASS | 01, 06 | missing and malformed header: 400 `CLIENT_MESSAGE_ID_INVALID`; on a store capped at 3, 6 header-less calls did not use any slot (3 valid calls then still 200, 4th 503) |
| CAP-09 | PASS | 01 | POST with JSON body, garbage JSON, 200 KB body: 200. GET/PUT/DELETE/PATCH: 401 (accepted by PM 2026-12-27; no 5xx) |
| CAP-10 | PASS | 02 | 200, `accessToken,tokenType,expiresIn,user`, refresh `Set-Cookie` present |
| CAP-11 | PASS | 02 | mixed-case (`dlUlUl`) and all-lowercase answers accepted with 200 |
| CAP-12 | PASS | 02 | missing/empty/blank/null `captchaId` or `captchaAnswer`, non-UUID, unknown user: all 400 `CAPTCHA_REQUIRED`; DB counts and user row unchanged; the challenge is not consumed (QA-04) |
| CAP-13 | PASS | 02 | wrong answer x3: 400 `CAPTCHA_INVALID`, `failed_login_attempts` 0 -> 0, ACTIVE, `user_security_events` and `refresh_tokens` counts unchanged |
| CAP-14 | PASS | 02 | random UUID: 400 `CAPTCHA_INVALID`, message identical to CAP-13 |
| CAP-15 | PASS | 02 | reuse after success: 400 `CAPTCHA_INVALID` |
| CAP-16 | PASS | 02 | right CAPTCHA, wrong password: 401 `INVALID_CREDENTIALS`, counter 0 -> 1; same challenge with the right password: 400 `CAPTCHA_INVALID` |
| CAP-17 | PASS | 02 | 40 challenges with a 6-char OCR answer: wrong answer first (all `CAPTCHA_INVALID`), then the OCR answer on the same id: 0 of 40 passed; the same OCR path succeeds about 38-60 percent on fresh ones (CAP-10/11/19), so P(0 of 40 by chance) is negligible |
| CAP-18 | PASS | 04, 04b | each challenge sent by its own clock: at age 240 s 11 of 15 succeeded (control); at age 302 s 0 of 30 succeeded, all `CAPTCHA_INVALID`. Live `CaptchaChallenge` count: +5 after 5 creates, back to baseline after 5 takes, 0 when idle (expired ones swept) |
| CAP-19 | PASS | 03 | 30 rounds of 12 simultaneous logins (barrier) on one id + OCR answer: 18 rounds had exactly one request past CAPTCHA (200), 12 rounds none (wrong OCR), **0 rounds with more than one**; the rest are `CAPTCHA_INVALID` |
| CAP-20 | PASS | 03 | user locked by 5 wrong passwords (DB: `LOCKED`, `locked_until` +15 min); right CAPTCHA + right password: 423 `ACCOUNT_TEMPORARILY_LOCKED`; same challenge again: 400 `CAPTCHA_INVALID` |
| CAP-21 | PASS | 03 | 20 wrong CAPTCHAs for a real user: all 400 `CAPTCHA_INVALID`; row `0|ACTIVE|-` before and after, event/token counts unchanged; a legitimate login afterwards is 200 |
| CAP-22 | PASS (injected) | 07 | store `save` made to throw (QA decorator on :18038): 503 `SERVICE_UNAVAILABLE`, no `image`/`captchaId` in body; 200 again once cleared. Natural "store full" is covered by CAP-24 |
| CAP-23 | PASS (injected) | 07 | store `take` made to throw: login 503 `SERVICE_UNAVAILABLE`, DB (events, tokens, user row) unchanged |
| CAP-24 | PASS | 06 | `CAPTCHA_MAX_CHALLENGES=3`: 3 x 200, 4th and 5th 503 `SERVICE_UNAVAILABLE` (no image); consuming one challenge frees one slot (200 then 503); after 305 s all expired, 200, then 200, 200, 503 |
| CAP-25 | PASS | 10 | 3646 log lines (DEBUG) from 4 instances scanned for the HMAC secret, 76 distinct submitted answers, HMAC (hex and base64) of 111 known id/answer pairs, and the full captchaIds: 0 hits. Only generic lines (`Đã sinh CAPTCHA mới`, `lý do=...`, `Kho CAPTCHA đầy`) |
| CAP-26 | PASS | build above | 1075 tests green x3; V1..V4 unchanged, no new migration |
| CAP-27 | PASS | 05 | `prod` with secret unset, empty, or 10 bytes, and `staging` unset: exit 1, `Refusing to start: CAPTCHA_HMAC_SECRET ...`, value never printed. Controls: `prod` + 40-byte secret starts; default (dev) without secret starts |

## Own cases (QA-NN, not part of the verdict)
| ID | Status | Evidence | Notes |
|---|---|---|---|
| QA-01 | PASS | 09 | LOCKED user + wrong CAPTCHA: 400 `CAPTCHA_INVALID`, not 423 (no lock oracle) |
| QA-02 | PASS | 09 | unknown user and known user with a wrong password, both with a valid CAPTCHA: identical 401 `INVALID_CREDENTIALS` and message |
| QA-03 | PASS | 09 | CORS preflight from `http://localhost:3000` for `/auth/captcha` and `/auth/login`: 200, `x-client-message-id` allowed |
| QA-04 | PASS | 02 | `CAPTCHA_REQUIRED` does not consume the challenge: the same id still logs in with 200 |
| QA-05 | PASS | 09 | `POST /auth/captcha` 1-2 ms |
| QA-06 | PASS | 09 | PNG 180x64 as designed |
| QA-07 | PASS | 09 | login with `text/plain` or form-encoded: 415 |
| QA-08 | PASS | 02 | body order: missing `identifier` plus missing CAPTCHA gives `VALIDATION_ERROR` first, as in ADR 0023 point 8 |
| QA-09 | PASS | 02 | numeric `captchaAnswer` and an unknown extra field: 400 `VALIDATION_ERROR` (strict JSON) |
| QA-10 | Observation | 02 | `captchaId` is parsed with `UUID.fromString` after `strip()`: surrounding spaces are tolerated, and Java's lenient forms such as `1-1-1-1-1` count as UUIDs, so they return `CAPTCHA_INVALID`, not `CAPTCHA_REQUIRED`. Harmless (still a 400, nothing consumed), only a small gap against "not a UUID -> CAPTCHA_REQUIRED" |
| QA-11 | Observation | 02 | surrounding whitespace around the answer is accepted (matches api-design: trim then uppercase) |
| QA-12 | Observation | 04 | expired challenges are only swept on `save` (at least 60 s apart) or when full, so after traffic stops they stay in memory until the next generate. Bounded by `max-challenges`; no functional effect, `take` always checks `expiresAt` |

## Not verified
- Real store failure modes other than "full" (CAP-22/23 use an injected store; the in-memory store itself cannot fail otherwise).
- OCR resistance of the image (out of scope); rate limiting, Redis, frontend (out of scope).
- Heap dump covers one instance and two challenges (CAP-07); the multi-challenge claim relies on the formula check plus the api-design.
- CAP-18 expiry was measured against real time only (no fake clock black-box); the 4 early failures are explained by wrong OCR guesses.

## Process notes
- A first CAP-18 run was flawed (all challenges were submitted at the age of the first one, so later ones were still valid; 6 of 30 returned 200). It is a QA script error, not a product defect; the rigorous rerun above replaces it.
- Early CAP-24 supplement was needed because my first script used an invalid login body; rerun shown in `06-store-full.log`.
