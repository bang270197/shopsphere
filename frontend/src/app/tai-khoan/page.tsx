import type { Metadata } from "next";
import { ProfileView } from "@/features/identity/ProfileView";

export const metadata: Metadata = { title: "Thông tin cá nhân" };

export default function Page() {
  return <ProfileView />;
}
