# Use cases — Storefront: customer order list

**Ticket:** [backlog/0013-storefront-phase5-order-list.md](../../backlog/0013-storefront-phase5-order-list.md) · **Surfaces:** app · **Tier:** Full · **Date:** 2026-12-20

## Summary
Signed-in customers see all of their orders at `/don-hang`, newest first, as cards with the order code, placed time, a representative product, the total, the payment method and two separate badges (order status, payment status). They can group by tab, search by order code, filter by order status, payment status and placed-date range, and open the detail or tracking screen from each card. The tabs are only a UI grouping of existing statuses; no new status exists.

## Actors
- **Customer** — signed in; sees only their own orders.
- **Visitor** — not signed in; redirected to sign-in and returned to the list (query kept).
- **Mock adapter** — `listOrders` filters, counts, sorts and pages the customer's orders.

## Use cases

Use-case IDs follow [test-cases.md](test-cases.md).

### UC-1 — View my orders (newest first, card content)
- **Actor:** Customer · **Preconditions:** session · **Trigger:** opens `/don-hang` (menu entry "Đơn hàng của tôi" in the account menu, header menu and mobile drawer).
- **Main flow:** 1. A skeleton shows while the list loads. 2. The first 10 orders appear, placed-at descending (ties broken by code, descending). 3. Each card is an `<article>` headed by the order code (monospace) with "Đặt lúc dd/MM/yyyy HH:mm", the first line's thumbnail (stacked frames hint at more lines), "<first product> × <quantity>", "và N sản phẩm khác" when there are more, "Tổng N sản phẩm", the total from the stored price snapshot, the payment-method label (Thanh toán khi nhận hàng (COD) / Thanh toán trực tuyến (mô phỏng)), two labelled badges "Trạng thái đơn hàng" and "Trạng thái thanh toán", and the button "Xem chi tiết". 4. "Đang hiển thị X / Y đơn hàng" sits under the list.
- **Alternative / error flows:** signed out → `/dang-nhap?next=<encoded /don-hang?query>` and back after sign-in · orders whose stored snapshot fails the seal check are left out and a warning "N đơn hàng không thể xác minh dữ liệu nên chưa được hiển thị." is shown · read failure → "Không thể tải đơn hàng" with "Tải lại".
- **Postconditions:** none (read only). A lapsed Mock Payment hold turns into "Đã hết hạn" by itself (the list re-reads at the earliest hold expiry).
- **Business rules:** everything shown is the order snapshot, never the live catalog; badges never merge; an order cancelled or rejected without any payment shows "Không phát sinh thanh toán" instead of a payment badge (an `EXPIRED` order keeps its "Thanh toán hết hạn" badge); no raw enum codes in the DOM.

```mermaid
flowchart TD
  A[Open /don-hang] --> B{Session?}
  B -- no --> L["/dang-nhap?next=/don-hang?…"]
  B -- yes --> C[Skeleton]
  C --> D[listOrders: owner only, lazy expiry, verify seal]
  D --> E{Customer has any order?}
  E -- no --> F["Bạn chưa có đơn hàng nào + Bắt đầu mua sắm"]
  E -- yes --> G{Any match for the filters?}
  G -- no --> H[No-match state + Xóa bộ lọc]
  G -- yes --> I[Cards newest first, 10 per step]
```

### UC-2 — Browse by tab
- **Actor:** Customer · **Trigger:** clicks a tab.
- **Main flow:** tabs are links (`aria-current="page"` on the current one), a horizontally scrollable row on phones: Tất cả · Chờ thanh toán · Đã xác nhận · Đang xử lý · Đang giao hàng · Đã hoàn thành · Đã hủy, each with its count. The mapping is strictly 1:1 to `PENDING_PAYMENT`, `CONFIRMED`, `PROCESSING`, `SHIPPED`, `COMPLETED`, `CANCELLED`; "Tất cả" is every status. URL: `tab=<token>`.
- **Alternative flows:** the three statuses with no tab (Đang kiểm tra tồn kho, Đã hết hạn, Bị từ chối do hết hàng) only appear under "Tất cả" and via the status filter; they are never folded into "Đã hủy" · a tab fixes the status, so the order-status dropdown is hidden and any `tt_don` is ignored · tab counts honour the search, payment and date filters but ignore the status filter.
- **Postconditions:** paging resets to the first page.

### UC-3 — Search by order code
- **Actor:** Customer · **Trigger:** types a code in "Tìm theo mã đơn hàng" and presses Enter or "Tìm".
- **Main flow:** the text is matched as a fragment, case-insensitively, ignoring all whitespace; the URL gets `ma=<text>` (trimmed, at most 40 characters) and a chip "Mã đơn: …" appears.
- **Alternative flows:** no match → see UC-6.

### UC-4 — Filter by status, payment status, date range
- **Actor:** Customer · **Trigger:** changes a filter (inline on desktop; on phones the "Bộ lọc" button opens a bottom sheet with the same fields and "Xem N đơn hàng").
- **Main flow:** "Trạng thái đơn hàng" (only on "Tất cả"; all nine statuses) → `tt_don`; "Trạng thái thanh toán" (Chờ thanh toán, Thanh toán thành công, Thanh toán hết hạn, Đã hoàn tiền, Đã hoàn tiền một phần) → `tt_tt`; "Ngày đặt hàng" with presets 7 / 30 / 90 ngày (today is the first day) or a custom "Từ ngày … đến …" range (inclusive, Vietnam calendar days) → `tu`, `den`. Each change writes the URL at once. Filters combine with AND; active filters are removable chips, plus "Xóa bộ lọc".
- **Alternative / error flows:** a start later than the end typed into the fields → alert "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc." and nothing is applied · an inverted range already in the URL → both dates ignored and the page explains ("Khoảng ngày trong đường dẫn đã được bỏ qua.") · a same-day range is valid · payment filtering uses the payment status the card shows, so a cancelled never-paid order is not returned by "Chờ thanh toán".
- **Business rules:** state is shareable and back-button safe: `ma`, `tab`, `tt_don`, `tt_tt`, `tu`, `den`, `trang` (see the API design for the Vietnamese tokens).

```mermaid
flowchart TD
  A[Change a filter / tab / search] --> B{Date range valid?}
  B -- no --> E[Show alert, apply nothing]
  B -- yes --> C[Write query string, page = 1]
  C --> D[listOrders with AND of all filters]
  D --> F[Cards, chips, tab counts, 'Đang hiển thị X / Y']
```

### UC-5 — Open detail / tracking from a card
- **Actor:** Customer · **Trigger:** "Xem chi tiết" or "Theo dõi đơn hàng" on a card.
- **Main flow:** "Xem chi tiết" → `/don-hang/<mã>`; "Theo dõi đơn hàng" → `/don-hang/<mã>/theo-doi`. Both carry the list's current query in `?from=` so "Quay lại danh sách đơn hàng" restores the filters.
- **Business rules:** "Theo dõi đơn hàng" appears when `canTrackOrder(order)` is true — `PENDING_PAYMENT`, `CONFIRMED`, `PROCESSING`, `SHIPPED`, `COMPLETED`, `CANCELLED`, `EXPIRED` — and never for `PENDING_INVENTORY` or `REJECTED_OUT_OF_STOCK`. The same function feeds `availableActions` on the detail page, so list, detail and tracking agree. No pay/cancel/reorder from the list.

### UC-6 — Empty and no-match states, paging
- **Actor:** Customer.
- **Flows:** customer without orders → "Bạn chưa có đơn hàng nào" and "Bắt đầu mua sắm" (no tabs) · filters match nothing → "Không tìm thấy đơn hàng phù hợp" with "Bạn đã tìm: mục "…"; Mã đơn: …" and "Xóa bộ lọc" · more than 10 matches → "Xem thêm" is a link to `trang=N+1` and page N shows the first N×10 orders; the progress line "Đang hiển thị X / Y đơn hàng" and a bar show how many are visible; the link disappears when all are shown.

```mermaid
stateDiagram-v2
  [*] --> Loading
  Loading --> NoOrders: overall = 0
  Loading --> NoMatch: overall > 0, total = 0
  Loading --> Showing: total > 0
  Showing --> Showing: Xem thêm (trang+1)
  Showing --> NoMatch: filter narrows to 0
  NoMatch --> Showing: Xóa bộ lọc
```

## Lifecycle
The list displays the order lifecycle defined in [0010](../backlog-0010-storefront-phase3b-checkout/use-case.md); it adds no states.

## Non-functional notes
- Performance: the mock filters in memory; the count and page are computed in one pass. A real backend needs a server-side list endpoint with the same query (and probably a count endpoint, a candidate).
- Security: owner-scoped (another customer's orders never returned); orders failing the snapshot seal are withheld and reported.
- Accessibility: tabs are links with `aria-current`; each card an `<article>` with the code as its heading; status is text plus icon dot, never colour alone; filters have labels; mobile filter sheet is a dialog.
- Seed data: the demo user gets 15 deterministic orders written once to the mock db (dated relative to the adapter clock, ~4 months): tab counts Tất cả 15 · Chờ thanh toán 1 · Đã xác nhận 2 · Đang xử lý 2 · Đang giao hàng 2 · Đã hoàn thành 3 · Đã hủy 2, plus one each of Đang kiểm tra tồn kho, Đã hết hạn, Bị từ chối do hết hàng. Tests default to an empty history.

## Assumptions & open questions
- Assumption: "Tất cả" counts all nine statuses (15), so the tab counts do not sum to it.
- Assumption: dates are interpreted in Vietnam time (UTC+7).
- Open: pay-now, cancel, reorder from the list, invoice download, order notes and a server-side count endpoint are candidates, not built.

## Out of scope
Order detail and tracking behaviour (0014, 0015), admin, backend, actions on cards other than view/track.

## Related
- API design: [api-design-app.md](api-design-app.md) · Test cases: [test-cases.md](test-cases.md) · Ticket: [backlog 0013](../../backlog/0013-storefront-phase5-order-list.md) · Builds on [0010](../backlog-0010-storefront-phase3b-checkout/api-design-app.md), [0011](../backlog-0011-storefront-phase3c-payment-results/use-case.md), [0012](../backlog-0012-storefront-phase4-customer-account/use-case.md)
