# QA report — Bug 0003: password show/hide control misaligned; eye icon

**Ticket:** [bugs/0003-password-toggle-misaligned-use-eye-icon.md](../../bugs/0003-password-toggle-misaligned-use-eye-icon.md) · **Test cases:** [test-cases.md](test-cases.md) · [impact-assessment-app.md](impact-assessment-app.md)
**Verdict:** PASS
**Date:** 2026-12-20
**Environment:** Playwright (Chromium, headless) from a scratch workspace outside `projects/`; the already-running Next.js dev server at http://localhost:3000 (not started or stopped by QA). New browser context per scenario. Viewports 1366x800 and 390x844. Pages `/dang-nhap`, `/dang-ky` (2 fields), `/admin/dang-nhap`. Test accounts from `ui-test-guide.md`. Evidence in `qa-evidence/qa-run/` (QA's own; the app agent's earlier screenshots in `qa-evidence/` are not used as evidence).

Alignment is measured from bounding boxes (`dyBtn`/`dySvg` = toggle / icon centre Y minus input centre Y, px). Full data: `qa-evidence/qa-run/measurements.json`, `measurements-summary.tsv`.

## Results

| ID | Status | Evidence | Notes |
|---|---|---|---|
| TC-01 | PASS | qa-run/TC-01-signin-hidden.png | Toggle button has no text, contains an SVG open eye, `aria-label="Hiện mật khẩu"`, input `type=password`. |
| TC-02 | PASS | qa-run/TC-02-signin-shown.png, TC-02-signin-hidden-again.png | Click 1: `type=text`, label "Ẩn mật khẩu", `aria-pressed=true`, icon changes to crossed eye (extra slash shape). Click 2: back to password, "Hiện mật khẩu", `aria-pressed=false`, identical open-eye SVG. Value `abc12345` kept. |
| TC-03 | PASS | qa-run/signin-d-f0-clean.png | 1366: dyBtn=0, dySvg=0, icon right inset 12 px from the input edge, button 44x44 fully inside the input box (does not touch the border). |
| TC-04 | PASS | qa-run/signin-d-error.png | After empty submit ("Nhập mật khẩu." shown, 4 px under the input): dyBtn=0, dySvg=0; error text box does not overlap the toggle. Also with a server-side error (QA-01). |
| TC-05 | PASS | qa-run/signup-d-error.png, TC-05-signup-f1.png, TC-05-admin-shown.png | `/dang-ky` both fields and `/admin/dang-nhap`: clean and error states at 1366 and 390 all dy=0, inset 12, 44x44. The two signup toggles are independent (sequence F0, F1, F0, F1 gives text/pw, text/text, pw/text, pw/pw). Admin toggles and swaps the icon. |
| TC-06 | PASS | qa-run/TC-06-signin.png, TC-06-admin.png | Valid credentials filled, toggle clicked twice on `/dang-nhap` and `/admin/dang-nhap`: URL unchanged, 0 navigations, 0 non-GET requests, no error message, field values kept, focus stays on the button. |
| TC-07 | PASS | qa-run/TC-07-long-shown.png | 43-char password shown, cursor at End: input padding-right 48 px vs toggle width 44 px; text area right edge is 6 px left of the toggle. |
| TC-08 | PASS | qa-run/TC-08-focus-ring.png | Tab from the field lands on the toggle; `:focus-visible`, 3 px solid teal outline; Enter and Space both toggle; no form submit. |
| TC-09 | PASS | qa-run/TC-09-signin-shown.png, TC-09-signup-shown.png, TC-09-admin-shown.png, signup-m-error.png | 390px on all 3 pages: toggle works (text/true then password/false), hit area 44x44, no horizontal overflow, alignment and error state dy=0. |
| TC-10 | PASS | qa-run/TC-10-signin-hidden.png, TC-10-signin-shown.png | `minhanh@example.vn` signs in and reaches `/tai-khoan` with the password hidden and with it shown. |
| TC-11 | PASS | qa-run/signin-d-f0-clean.png, signup-d-error.png, signin-m-error.png | Teal icon on the input, hover colour changes (grey to teal), consistent across the 4 fields and 3 forms. Visual review only; no design reference to diff against. |
| QA-01 | PASS | qa-run/QA-01-wrong-password-shown.png | Server-side "Email/số điện thoại hoặc mật khẩu không đúng." with the toggle shown: dy=0. |
| QA-02 | PASS (info) | qa-run/QA-02-320px-signup.png | At 320px the page scrolls horizontally by 10 px (330 vs 320) because of the site header (`NAV` / cart link right=330); the same overflow exists on `/` and `/dang-nhap`, none at 360px. Not caused by this fix, outside the 390px scope. Recommend a separate ticket. Hover colour change confirmed. |

**Counts:** 13 passed / 0 failed / 0 blocked (11 TC + 2 QA; TC-06 and TC-10 each ran as two sub-runs, all passed).

## Not verified
- Firefox, Safari, Edge (and native browser reveal icons; out of scope).
- Screen-reader announcement (only the attributes `aria-label`, `aria-pressed`, `aria-controls` were inspected).
- Other password fields that may exist in screens not present in the app (no change-password screen exists per the guide).

## Doc drift (not failures)
- My first script run flagged TC-05 and TC-10 as FAIL; both were script faults (state read before React re-render, wrong form selected). Re-run with correct selectors passed. No product defect.
- TC-04: the error text is prefixed by a small "!" icon (visible text "! Nhập mật khẩu."); intent matches.
