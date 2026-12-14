"use client";

import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useMemo } from "react";
import { Breadcrumb } from "@/components/Breadcrumb";
import { EmptyState } from "@/components/EmptyState";
import { signInHref } from "@/features/identity/safeNext";
import { isSigningOut } from "@/features/identity/signOutFlow";
import { useSession } from "@/features/identity/useSession";
import type { Order } from "@/lib/models/order";
import { OrderCard } from "./OrderCard";
import { OrderListFilters } from "./OrderListFilters";
import { OrderListTabs } from "./OrderListTabs";
import { INVERTED_RANGE_MESSAGE } from "./dateRangeMessage";
import { ORDER_LIST_PATH, activeFilterChips, buildOrderListHref, describeSearch, hasActiveFilters, parseOrderListSearch, tabLabel, toListQuery, type OrderListState } from "./orderListUrl";
import { useOrderList } from "./useOrderList";

export function OrderListSkeleton() {
  return (
    <div role="status" aria-label="Đang tải đơn hàng" className="space-y-4">
      {[0, 1, 2].map((i) => (
        <div key={i} className="h-52 animate-pulse rounded-slot bg-line md:h-44" />
      ))}
    </div>
  );
}

function Chips({ state }: { state: OrderListState }) {
  const chips = activeFilterChips(state);
  if (chips.length === 0) return null;
  return (
    <ul aria-label="Bộ lọc đang áp dụng" className="flex flex-wrap items-center gap-2">
      {chips.map((chip) => (
        <li key={chip.key}>
          <Link
            href={buildOrderListHref(state, chip.patch)}
            scroll={false}
            aria-label={`Bỏ lọc ${chip.label}`}
            className="flex min-h-9 items-center gap-1.5 rounded-full bg-lagoon-soft py-1 pl-3 pr-2 text-sm font-medium text-lagoon-deep hover:bg-lagoon hover:text-shell"
          >
            {chip.label}
            <span aria-hidden="true" className="text-base leading-none">
              ×
            </span>
          </Link>
        </li>
      ))}
      <li>
        <Link href={ORDER_LIST_PATH} className="inline-flex min-h-9 items-center px-2 text-sm font-semibold text-sale hover:underline">
          Xóa bộ lọc
        </Link>
      </li>
    </ul>
  );
}

function NoMatch({ state }: { state: OrderListState }) {
  const searched = describeSearch(state);
  return (
    <div className="flex flex-col items-center rounded-slot border-2 border-dashed border-line bg-shell px-6 py-14 text-center">
      <span aria-hidden="true" className="mb-4 size-10 rounded-full border-4 border-marigold" />
      <p className="font-display text-lg font-semibold">Không tìm thấy đơn hàng phù hợp</p>
      {searched.length > 0 ? (
        <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">Bạn đã tìm: {searched.join("; ")}.</p>
      ) : (
        <p className="mt-1.5 max-w-[48ch] text-sm text-ink-soft">Chưa có đơn hàng nào ở mục này.</p>
      )}
      <Link href={ORDER_LIST_PATH} className="mt-5 rounded-tile bg-lagoon px-5 py-2.5 text-sm font-semibold text-shell hover:bg-lagoon-deep">
        {hasActiveFilters(state) || state.tab !== "all" ? "Xóa bộ lọc" : "Về trang chủ"}
      </Link>
    </div>
  );
}

function LoadMore({ state, shown, total }: { state: OrderListState; shown: number; total: number }) {
  return (
    <div className="mt-8 flex flex-col items-center gap-3">
      <p role="status" className="text-sm text-ink-soft">
        Đang hiển thị {shown} / {total} đơn hàng
      </p>
      <div aria-hidden="true" className="h-1 w-48 overflow-hidden rounded-full bg-line">
        <div className="h-full rounded-full bg-lagoon" style={{ width: `${Math.round((shown / total) * 100)}%` }} />
      </div>
      {shown < total && (
        <Link href={buildOrderListHref(state, { page: state.page + 1 })} scroll={false} className="mt-1 rounded-tile border-2 border-lagoon bg-shell px-10 py-3 text-sm font-semibold text-lagoon hover:bg-lagoon-soft">
          Xem thêm
        </Link>
      )}
    </div>
  );
}

function Frame({ children }: { children: React.ReactNode }) {
  return (
    <div className="mx-auto max-w-7xl px-3 pb-12 pt-4 md:px-8">
      <Breadcrumb items={[{ label: "Trang chủ", href: "/" }, { label: "Tài khoản", href: "/tai-khoan" }, { label: "Đơn hàng của tôi" }]} />
      <div className="mt-4 space-y-4">{children}</div>
    </div>
  );
}

/** /don-hang: the signed-in customer's orders, newest first. Signed-out visitors go to sign-in and return here. */
export function OrderListPage() {
  const router = useRouter();
  const pathname = usePathname();
  const search = useSearchParams();
  const { status, user } = useSession();
  const state = useMemo(() => parseOrderListSearch(search), [search]);
  const query = useMemo(() => toListQuery(state), [state]);
  const load = useOrderList(query, status === "ready" && !!user);

  const here = `${pathname}${search.toString() ? `?${search.toString()}` : ""}`;
  useEffect(() => {
    if ((status === "ready" && !user && !isSigningOut()) || load.status === "unauthenticated") router.replace(signInHref(here));
  }, [status, user, load.status, here, router]);

  if (status === "loading" || !user || load.status === "unauthenticated") {
    return (
      <Frame>
        <OrderListSkeleton />
      </Frame>
    );
  }

  const header = (
    <div>
      <h1 className="font-display text-2xl font-bold tracking-tight md:text-3xl">Đơn hàng của tôi</h1>
      <p className="mt-1 text-sm text-ink-soft">Xem lại và theo dõi tất cả đơn hàng của bạn, mới nhất ở trên.</p>
    </div>
  );

  if (load.status === "loading") {
    return (
      <Frame>
        {header}
        <OrderListSkeleton />
      </Frame>
    );
  }
  if (load.status === "error") {
    return (
      <Frame>
        {header}
        <EmptyState title="Không thể tải đơn hàng" message="Đã có lỗi khi đọc danh sách đơn hàng. Vui lòng tải lại trang." href={ORDER_LIST_PATH} action="Tải lại" />
      </Frame>
    );
  }

  const { result, stale } = load;
  if (result.overall === 0 && result.unverified === 0) {
    return (
      <Frame>
        {header}
        <EmptyState title="Bạn chưa có đơn hàng nào" message="Khi bạn đặt hàng, đơn hàng sẽ xuất hiện ở đây để bạn xem lại và theo dõi." href="/" action="Bắt đầu mua sắm" />
      </Frame>
    );
  }

  const orders: Order[] = result.items;
  return (
    <Frame>
      {header}
      <OrderListTabs state={state} counts={result.tabCounts} />
      <OrderListFilters state={state} total={result.total} />
      {state.dateRangeInvalid && (
        <p role="alert" className="rounded-tile bg-sale-soft px-4 py-3 text-sm font-medium text-sale-deep">
          {INVERTED_RANGE_MESSAGE} Khoảng ngày trong đường dẫn đã được bỏ qua.
        </p>
      )}
      {result.unverified > 0 && (
        <p role="alert" className="rounded-tile bg-amber-soft px-4 py-3 text-sm font-medium text-amber-deep">
          {result.unverified} đơn hàng không thể xác minh dữ liệu nên chưa được hiển thị.
        </p>
      )}
      <Chips state={state} />
      <section aria-label="Danh sách đơn hàng" aria-busy={stale} className={stale ? "opacity-60" : undefined}>
        <h2 className="sr-only">
          {state.tab === "all" ? "Tất cả đơn hàng" : `Đơn hàng: ${tabLabel(state.tab)}`}
        </h2>
        {orders.length === 0 ? (
          <NoMatch state={state} />
        ) : (
          <>
            <ul className="space-y-4">
              {orders.map((order) => (
                <li key={order.code}>
                  <OrderCard order={order} listSearch={search.toString()} />
                </li>
              ))}
            </ul>
            <LoadMore state={state} shown={orders.length} total={result.total} />
          </>
        )}
      </section>
    </Frame>
  );
}

