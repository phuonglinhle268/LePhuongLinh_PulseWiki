/**
 * Khung hiển thị lỗi từ máy chủ theo chuẩn giao diện người dùng cuối.
 * Hiển thị dạng thanh thông báo trượt từ lề phải màn hình và tự động ẩn sau 3 giây.
 */

import { useEffect, useState } from "react";
import { AlertCircle, X } from "lucide-react";
import { ApiError } from "../../api/client";
import { ToastPortal } from "./ToastPortal";

interface ErrorBannerProps {
  error: unknown;
  title?: string;
  onDismiss?: () => void;
  autoHideMs?: number;
}

/** Hiển thị thông báo lỗi trượt từ lề phải và tự động ẩn sau {@code autoHideMs} (mặc định 3000ms). */
export function ErrorBanner({ error, title, onDismiss, autoHideMs = 3000 }: ErrorBannerProps) {
  const [dismissed, setDismissed] = useState(false);

  useEffect(() => {
    setDismissed(false);
  }, [error]);

  useEffect(() => {
    if (!error || dismissed || autoHideMs <= 0) {
      return;
    }
    const timer = window.setTimeout(() => {
      setDismissed(true);
      onDismiss?.();
    }, autoHideMs);
    return () => window.clearTimeout(timer);
  }, [error, dismissed, onDismiss, autoHideMs]);

  if (!error || dismissed) return null;

  const isApiErr = error instanceof ApiError;
  const message = isApiErr
    ? error.message
    : error instanceof Error
      ? error.message
      : String(error);
  const fieldErrors = isApiErr ? error.getFieldErrors() : [];

  function handleClose() {
    setDismissed(true);
    onDismiss?.();
  }

  return (
    <ToastPortal>
      <div
        role="alert"
        className="pointer-events-auto w-full animate-slide-in-right rounded-xl border border-rose-200 bg-rose-50/95 backdrop-blur-sm px-4 py-3 text-sm text-rose-800 shadow-lg flex items-start gap-3"
      >
        <AlertCircle className="w-4 h-4 text-rose-600 shrink-0 mt-0.5" />
        <div className="flex-1 min-w-0 space-y-1">
          {title && <div className="font-semibold text-rose-900">{title}</div>}
          <p className="leading-relaxed">{message}</p>
          {fieldErrors.length > 0 && (
            <ul className="list-disc pl-5 text-xs space-y-0.5 text-rose-700 pt-1">
              {fieldErrors.map((item, idx) => (
                <li key={`${item.field}-${idx}`}>{item.message}</li>
              ))}
            </ul>
          )}
        </div>
        <button
          type="button"
          onClick={handleClose}
          className="text-rose-500 hover:text-rose-800 p-1 rounded-lg hover:bg-rose-100/70 transition-colors shrink-0"
          aria-label="Đóng thông báo lỗi"
        >
          <X className="w-4 h-4" />
        </button>
      </div>
    </ToastPortal>
  );
}
