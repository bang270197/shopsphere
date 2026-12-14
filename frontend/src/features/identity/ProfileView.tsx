"use client";

import Link from "next/link";
import { formatIsoDate } from "@/lib/format";
import { vietnamDate } from "@/lib/api/accountRules";
import { Avatar } from "./Avatar";
import { GENDER_LABEL } from "./profileLabels";
import { useSession } from "./useSession";

/** Thông tin cá nhân: the read view of the profile. */
export function ProfileView() {
  const { user } = useSession();
  if (!user) return null;
  const rows: { label: string; value: string | undefined }[] = [
    { label: "Họ và tên", value: user.name },
    { label: "Email", value: user.email },
    { label: "Số điện thoại", value: user.phone },
    { label: "Giới tính", value: user.gender ? GENDER_LABEL[user.gender] : undefined },
    { label: "Ngày sinh", value: user.birthDate ? formatIsoDate(user.birthDate) : undefined },
  ];
  return (
    <section aria-labelledby="profile-title" className="rounded-slot bg-shell ring-1 ring-line">
      <header className="flex flex-wrap items-center gap-4 border-b border-line p-4 md:p-6">
        <Avatar name={user.name} className="size-16 text-2xl" />
        <div className="min-w-48 flex-1">
          <h1 id="profile-title" className="font-display text-2xl font-bold tracking-tight">
            Thông tin cá nhân
          </h1>
          <p className="mt-0.5 text-sm text-ink-soft">Thành viên từ {formatIsoDate(vietnamDate(Date.parse(user.createdAt)))}</p>
        </div>
        <Link href="/tai-khoan/cap-nhat" className="grid min-h-11 w-full place-items-center rounded-tile bg-lagoon px-5 text-sm font-semibold text-shell hover:bg-lagoon-deep sm:w-auto">
          Cập nhật hồ sơ
        </Link>
      </header>
      <dl className="divide-y divide-line px-4 md:px-6">
        {rows.map((row) => (
          <div key={row.label} className="grid gap-0.5 py-3.5 sm:grid-cols-[11rem_minmax(0,1fr)] sm:gap-4">
            <dt className="text-sm text-ink-soft">{row.label}</dt>
            <dd className={`break-words text-base ${row.value ? "font-medium" : "text-ink-soft"}`}>{row.value ?? "Chưa cập nhật"}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}
