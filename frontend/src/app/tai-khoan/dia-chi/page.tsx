import type { Metadata } from "next";
import { AddressBookPage } from "@/features/identity/AddressBookPage";

export const metadata: Metadata = { title: "Địa chỉ giao hàng" };

export default function Page() {
  return <AddressBookPage />;
}
