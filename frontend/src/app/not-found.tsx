import { EmptyState } from "@/components/EmptyState";

export default function NotFound() {
  return (
    <div className="mx-auto max-w-2xl px-5 py-16">
      <EmptyState title="Không tìm thấy trang" message="Đường dẫn có thể đã thay đổi hoặc không tồn tại." />
    </div>
  );
}
