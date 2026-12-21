/**
 * Khung thông báo thành công chuẩn giao diện người dùng cuối:
 * trượt từ lề phải màn hình, chỉ dùng nút biểu tượng dấu X và tự động ẩn sau 3 giây.
 */

import { useEffect, useState } from "react";
import { CheckCircle2, X } from "lucide-react";
import { ToastPortal } from "./ToastPortal";

interface SuccessBannerProps {
  message: string | null;
  onDismiss: () => void;
  autoHideMs?: number;
}

/** Hiển thị thông báo thành công trượt từ lề phải, tự động ẩn sau {@code autoHideMs} (mặc định 3000ms). */
export function SuccessBanner({ message, onDismiss, autoHideMs = 3000 }: SuccessBannerProps) {
  const [dismissed, setDismissed] = useState(false);

  useEffect(() => {
    setDismissed(false);
  }, [message]);

  useEffect(() => {
    if (!message || dismissed || autoHideMs <= 0) {
      return;
    }
    const timer = window.setTimeout(() => {
      setDismissed(true);
      onDismiss();
    }, autoHideMs);
    return () => window.clearTimeout(timer);
  }, [message, dismissed, onDismiss, autoHideMs]);

  if (!message || dismissed) {
    return null;
  }

  function handleClose() {
    setDismissed(true);
    onDismiss();
  }

  return (
    <ToastPortal>
      <div
        role="status"
        className="pointer-events-auto w-full animate-slide-in-right rounded-xl border border-emerald-200 bg-emerald-50/95 backdrop-blur-sm px-4 py-3 text-sm text-emerald-800 shadow-lg flex items-center justify-between gap-3"
      >
        <div className="flex items-center gap-2.5 min-w-0">
          <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
          <span className="leading-relaxed">{message}</span>
        </div>
        <button
          type="button"
          onClick={handleClose}
          aria-label="Đóng thông báo"
          className="text-emerald-700 hover:text-emerald-900 p-1 rounded-lg hover:bg-emerald-100/70 transition-colors shrink-0"
        >
          <X className="w-4 h-4" />
        </button>
      </div>
    </ToastPortal>
  );
}
