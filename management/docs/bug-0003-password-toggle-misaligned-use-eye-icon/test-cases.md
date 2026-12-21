# Test cases — Bug 0003: password show/hide control misaligned; use an eye icon

**Ticket:** [bugs/0003-password-toggle-misaligned-use-eye-icon.md](../../bugs/0003-password-toggle-misaligned-use-eye-icon.md) · **Source:** BA (PM) · **Date:** 2026-12-20

## Scope
Every password input (`PasswordField`): `/dang-nhap`, `/dang-ky` (two fields), `/admin/dang-nhap`. Browser (Playwright), dev server, viewports 1366px and ~390px.

## Test cases

| ID | Priority | Use case | Preconditions | Steps | Expected result |
|---|---|---|---|---|---|
| TC-01 | P0 | Eye icon | Signed out | 1. Open `/dang-nhap` 2. Look at the password field | An eye icon (not text) sits inside the input on the right; password is hidden |
| TC-02 | P0 | Toggle | As TC-01, type `abc12345` | 1. Click the icon 2. Click again | First click: text visible, icon becomes a crossed-out eye, label "Ẩn mật khẩu", `aria-pressed=true`; second click: hidden again, open eye, "Hiện mật khẩu" |
| TC-03 | P0 | Alignment | As TC-01 | 1. Measure icon vs input | Icon centred vertically on the input, right edge inside the input, no overlap with the border |
| TC-04 | P0 | Alignment | `/dang-nhap`, submit empty to show error text under the field | 1. Check the icon position | Icon still centred on the input (not shifted by the error), does not overlap the error text |
| TC-05 | P0 | Coverage | Signed out | 1. Repeat TC-01..03 on `/dang-ky` (both password fields) and `/admin/dang-nhap` | Same behaviour on every field; each toggles independently |
| TC-06 | P0 | No side effect | Form filled | 1. Click the icon | Form is NOT submitted; value and focus behaviour intact |
| TC-07 | P1 | Text clearance | Type a 30+ character password, shown | 1. Check the end of the text | Text never runs under the icon |
| TC-08 | P1 | Keyboard | `/dang-nhap` | 1. Tab from the field to the icon 2. Press Enter/Space | Icon is focusable with a visible focus ring; toggles |
| TC-09 | P1 | Mobile | Viewport 390px | 1. Repeat TC-02..04 | Works, hit area at least ~40px, no overflow |
| TC-10 | P1 | Regression | Valid demo user | 1. Sign in via `/dang-nhap` with the toggle shown, then hidden | Sign-in still works either way |
| TC-11 | P2 | Visual | Any | 1. Take a screenshot of each form | Looks consistent with the design (colour, hover) |

Priority: **P0** = must pass to ship · **P1** = should pass · **P2** = nice to have. A failing P0/P1 makes the QA verdict `FAIL`.

## Test data
Demo user from `frontend/documents/ui-test-guide.md` section A; staff credentials from the same guide for `/admin/dang-nhap`.

## Out of scope
Password strength meter, validation rules, Safari/Firefox/Edge native reveal icon.
