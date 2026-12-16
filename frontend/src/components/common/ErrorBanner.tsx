/**
 * Khung hiển thị lỗi từ máy chủ theo chuẩn giao diện người dùng cuối.
 * Chỉ hiển thị thông báo tiếng Việt thân thiện, không lộ mã kỹ thuật nội bộ.
 */

import { AlertCircle, X } from "lucide-react";
import { ApiError } from "../../api/client";

interface ErrorBannerProps {
  error: unknown;
  title?: string;
  onDismiss?: () => void;
}

/** Hiển thị thông báo lỗi rõ ràng từ phản hồi API kèm danh sách chi tiết trường (nếu có). */
export function ErrorBanner({ error, title, onDismiss }: ErrorBannerProps) {
  if (!error) return null;

  const isApiErr = error instanceof ApiError;
  const message = isApiErr
    ? error.message
    : error instanceof Error
      ? error.message
      : String(error);
  const fieldErrors = isApiErr ? error.getFieldErrors() : [];

  return (
    <div
      role="alert"
      className="animate-pop-in rounded-xl border border-rose-200 bg-rose-50/90 px-4 py-3 text-sm text-rose-800 flex items-start gap-3"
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
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className="text-rose-500 hover:text-rose-800 p-1 rounded-lg hover:bg-rose-100/70 transition-colors"
          aria-label="Đóng thông báo lỗi"
        >
          <X className="w-4 h-4" />
        </button>
      )}
    </div>
  );
}
