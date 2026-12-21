# Docs index

Delivery docs written by sub-agents when a ticket is done — one folder per ticket, named after the ticket file.

```
docs/backlog-0012-user-settings/     ← feature ticket  (backlog/0012-user-settings.md)
  use-case.md                        one per ticket, written by the doc lead
  api-design-<surface>.md            one per surface that exposes/introduces an interface
  test-cases.md                      written by the BA (the PM) when the ticket is opened
  qa-report.md                       written by the qa agent (+ qa-evidence/)
docs/bug-0003-login-timeout/         ← bug ticket      (bugs/0003-login-timeout.md)
  impact-assessment-<surface>.md     one per surface fixed
  test-cases.md                      written by the BA (the PM) when the ticket is opened
  qa-report.md                       written by the qa agent (+ qa-evidence/)
```

Rules: see [pm-playbook.md → "Documentation bar"](../pm-playbook.md). Templates: [use-case](../templates/doc-use-case.md) · [api-design](../templates/doc-api-design.md) · [impact-assessment](../templates/doc-impact-assessment.md) · [test-cases](../templates/doc-test-cases.md).
`board-doctor` checks this index against the folders — add the row when a ticket's docs land.

| Ticket | Kind | Tier | Surfaces | Docs | Status |
|---|---|---|---|---|---|
| [backlog 0010](../backlog/0010-storefront-phase3b-checkout.md) storefront phase 3b: checkout and order placement | feature | Full | app | [use-case](backlog-0010-storefront-phase3b-checkout/use-case.md) · [api-design-app](backlog-0010-storefront-phase3b-checkout/api-design-app.md) · [test-cases](backlog-0010-storefront-phase3b-checkout/test-cases.md) | docs written; [qa-report](backlog-0010-storefront-phase3b-checkout/qa-report.md): PASS (28 TC + 2 QA) |
| [backlog 0011](../backlog/0011-storefront-phase3c-payment-results.md) storefront phase 3c: order-state screens, mock gateway, gallery | feature | Light | app | [use-case](backlog-0011-storefront-phase3c-payment-results/use-case.md) · API design N/A (consumes 0010 api-design-app) · [test-cases](backlog-0011-storefront-phase3c-payment-results/test-cases.md) | docs written; [qa-report](backlog-0011-storefront-phase3c-payment-results/qa-report.md): PASS (26 TC) |
| [backlog 0012](../backlog/0012-storefront-phase4-customer-account.md) storefront phase 4: customer account (sign-in, sign-up, profile, addresses) | feature | Full | app | [use-case](backlog-0012-storefront-phase4-customer-account/use-case.md) · [api-design-app](backlog-0012-storefront-phase4-customer-account/api-design-app.md) · [test-cases](backlog-0012-storefront-phase4-customer-account/test-cases.md) | docs written; [qa-report](backlog-0012-storefront-phase4-customer-account/qa-report.md): PASS (22 TC + 4 QA) |
| [backlog 0013](../backlog/0013-storefront-phase5-order-list.md) storefront: customer order list | feature | Full | app | [use-case](backlog-0013-storefront-phase5-order-list/use-case.md) · [api-design-app](backlog-0013-storefront-phase5-order-list/api-design-app.md) · [test-cases](backlog-0013-storefront-phase5-order-list/test-cases.md) | docs written; [qa-report](backlog-0013-storefront-phase5-order-list/qa-report.md): PASS (22 TC + 2 QA) |
| [backlog 0014](../backlog/0014-storefront-order-detail.md) storefront: order detail page | feature | Light | app | [use-case](backlog-0014-storefront-order-detail/use-case.md) · API design N/A (consumes 0010 api-design-app) · [test-cases](backlog-0014-storefront-order-detail/test-cases.md) | docs written; [qa-report](backlog-0014-storefront-order-detail/qa-report.md): PASS (25 TC + 3 QA) |
| [backlog 0015](../backlog/0015-storefront-order-tracking.md) storefront: order tracking screen | feature | Light | app | [use-case](backlog-0015-storefront-order-tracking/use-case.md) · API design N/A (consumes 0010 api-design-app) · [test-cases](backlog-0015-storefront-order-tracking/test-cases.md) | docs written; [qa-report](backlog-0015-storefront-order-tracking/qa-report.md): PASS (25 TC + 3 QA) |
| [bug 0001](../bugs/0001-cart-emptied-when-order-rejected.md) cart emptied when order rejected | bug | Light | app | [impact-assessment-app](bug-0001-cart-emptied-when-order-rejected/impact-assessment-app.md) · [test-cases](bug-0001-cart-emptied-when-order-rejected/test-cases.md) | docs written; [qa-report](bug-0001-cart-emptied-when-order-rejected/qa-report.md): PASS (7 TC + 1 QA) |
| [bug 0002](../bugs/0002-category-mega-menu-closes-on-hover.md) category mega menu closes on hover | bug | Light | app | [impact-assessment-app](bug-0002-category-mega-menu-closes-on-hover/impact-assessment-app.md) | docs written; [qa-report](bug-0002-category-mega-menu-closes-on-hover/qa-report.md) PASS |
| [bug 0003](../bugs/0003-password-toggle-misaligned-use-eye-icon.md) password toggle misaligned; use eye icon | bug | Light | app | [impact-assessment-app](bug-0003-password-toggle-misaligned-use-eye-icon/impact-assessment-app.md) | docs written; [qa-report](bug-0003-password-toggle-misaligned-use-eye-icon/qa-report.md) PASS |
| [bug 0004](../bugs/0004-horizontal-scroll-at-320px-header.md) page scrolls horizontally at 320px (site header) | bug | Light | app | [impact-assessment-app](bug-0004-horizontal-scroll-at-320px-header/impact-assessment-app.md) · [test-cases](bug-0004-horizontal-scroll-at-320px-header/test-cases.md) | docs written; [qa-report](bug-0004-horizontal-scroll-at-320px-header/qa-report.md): PASS (6 TC + 2 QA) |
| [bug 0005](../bugs/0005-rootlayout-error-in-dev-overlay.md) RootLayout hydration error in dev overlay (browser-extension attrs on body) | bug | Light | app | [impact-assessment-app](bug-0005-rootlayout-error-in-dev-overlay/impact-assessment-app.md) · [test-cases](bug-0005-rootlayout-error-in-dev-overlay/test-cases.md) | docs written; [qa-report](bug-0005-rootlayout-error-in-dev-overlay/qa-report.md): PASS (5 TC + 1 QA) |
| [bug 0006](../bugs/0006-admin-inventory-tabs-overflow-narrow.md) `/admin/ton-kho` scrolls horizontally on narrow screens (tab row) | bug | Light | app | [impact-assessment-app](bug-0006-admin-inventory-tabs-overflow-narrow/impact-assessment-app.md) · [test-cases](bug-0006-admin-inventory-tabs-overflow-narrow/test-cases.md) | docs written; [qa-report](bug-0006-admin-inventory-tabs-overflow-narrow/qa-report.md): PASS (4 TC + 1 QA) |
| frontend smoke (backlog 0006–0023, bug 0001) | smoke | — | app | [qa-report](qa-smoke-frontend-2026-12-18/qa-report.md) (no use-case/test-cases yet) | BLOCKED (formal); smoke 75 pass / 0 fail / 2 blocked |
