/**
 * Thẻ trạng thái (Badge) chuẩn bảng màu Fresh Warm Editorial dùng chung toàn hệ thống.
 */

import type { ReactNode } from "react";

export type BadgeVariant =
  | "neutral"
  | "brand"
  | "ai"
  | "success"
  | "warning"
  | "danger";

const VARIANT_CLASSES: Record<BadgeVariant, string> = {
  neutral: "bg-surface-container text-ink-muted border-line",
  brand: "bg-brand-soft text-brand border-brand/20",
  ai: "bg-ai-soft text-ai border-ai/20",
  success: "bg-emerald-50 text-emerald-700 border-emerald-200",
  warning: "bg-amber-50 text-amber-800 border-amber-200",
  danger: "bg-rose-50 text-rose-700 border-rose-200",
};

interface StatusBadgeProps {
  variant?: BadgeVariant;
  children: ReactNode;
  className?: string;
}

/** Hiển thị nhãn trạng thái gọn gàng, đồng bộ màu sắc SRS v3.0. */
export function StatusBadge({
  variant = "neutral",
  children,
  className = "",
}: StatusBadgeProps) {
  return (
    <span
      className={`inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium border whitespace-nowrap ${VARIANT_CLASSES[variant]} ${className}`}
    >
      {children}
    </span>
  );
}
