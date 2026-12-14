import type { Metadata } from "next";
import { ProfileEditForm } from "@/features/identity/ProfileEditForm";

export const metadata: Metadata = { title: "Cập nhật hồ sơ" };

export default function Page() {
  return <ProfileEditForm />;
}
