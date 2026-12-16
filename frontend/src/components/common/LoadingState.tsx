/**
 * Trạng thái đang tải (Loading) dùng chung cho các bảng dữ liệu và trang quản trị.
 */

import { Loader2 } from "lucide-react";

interface LoadingStateProps {
  message?: string;
}

/** Hiển thị spinner tinh gọn kèm mô tả tiếng Việt. */
export function LoadingState({ message = "Đang tải dữ liệu..." }: LoadingStateProps) {
  return (
    <div className="py-12 px-6 flex flex-col items-center justify-center text-center gap-3 text-ink-muted">
      <Loader2 className="w-6 h-6 animate-spin text-brand" />
      <p className="text-sm">{message}</p>
    </div>
  );
}
