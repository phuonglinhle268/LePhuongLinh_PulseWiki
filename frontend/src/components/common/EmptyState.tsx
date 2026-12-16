/**
 * Trạng thái trống (Empty State) chuẩn thiết kế Editorial cho danh sách/bảng chưa có dữ liệu.
 */

import type { ReactNode } from "react";
import { Inbox } from "lucide-react";

interface EmptyStateProps {
  title: string;
  description?: string;
  action?: ReactNode;
}

/** Hiển thị khối Empty State rõ ràng cùng nút hành động gợi ý nếu có. */
export function EmptyState({ title, description, action }: EmptyStateProps) {
  return (
    <div className="py-12 px-6 rounded-xl border border-dashed border-line bg-sidebar/50 flex flex-col items-center justify-center text-center gap-2">
      <div className="w-10 h-10 rounded-full bg-surface-container flex items-center justify-center text-ink-muted mb-1">
        <Inbox className="w-5 h-5" />
      </div>
      <h3 className="text-sm font-semibold text-ink">{title}</h3>
      {description && (
        <p className="text-xs text-ink-muted max-w-md leading-relaxed">{description}</p>
      )}
      {action && <div className="mt-3">{action}</div>}
    </div>
  );
}
