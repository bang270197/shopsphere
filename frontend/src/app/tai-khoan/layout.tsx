import { AccountShell } from "@/features/identity/AccountShell";

export default function Layout({ children }: { children: React.ReactNode }) {
  return <AccountShell>{children}</AccountShell>;
}
