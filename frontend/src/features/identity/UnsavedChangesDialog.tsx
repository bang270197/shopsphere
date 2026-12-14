"use client";

import { Dialog } from "@/components/Dialog";

/** Asks before leaving a form with typed changes. */
export function UnsavedChangesDialog({ open, onStay, onLeave }: { open: boolean; onStay: () => void; onLeave: () => void }) {
  return (
    <Dialog open={open} onClose={onStay} title="Thay đổi chưa được lưu">
      <p className="text-sm">Nếu rời khỏi trang này, các thông tin bạn vừa nhập sẽ không được lưu.</p>
      <div className="mt-5 flex flex-col-reverse gap-3 md:flex-row md:justify-end">
        <button type="button" onClick={onLeave} className="min-h-11 rounded-tile border-2 border-line px-5 text-sm font-semibold hover:bg-mist">
          Rời đi, không lưu
        </button>
        <button type="button" onClick={onStay} className="min-h-11 rounded-tile bg-lagoon px-6 text-sm font-semibold text-shell hover:bg-lagoon-deep">
          Ở lại chỉnh sửa
        </button>
      </div>
    </Dialog>
  );
}
