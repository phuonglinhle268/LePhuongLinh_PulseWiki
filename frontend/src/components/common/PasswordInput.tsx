/**
 * Thành phần ô nhập mật khẩu dùng chung có nút Ẩn / Hiện mật khẩu (Eye / EyeOff),
 * viền báo lỗi trực tiếp và liên kết chuẩn trợ năng (aria-describedby).
 */

import { useState, type FocusEvent } from "react";
import { Eye, EyeOff } from "lucide-react";

interface PasswordInputProps {
  id: string;
  value: string;
  onChange: (value: string) => void;
  onBlur?: (event: FocusEvent<HTMLInputElement>) => void;
  placeholder?: string;
  autoComplete?: string;
  disabled?: boolean;
  error?: string;
}

/** Ô nhập mật khẩu có nút bật/tắt hiển thị ký tự và hiển thị lỗi đỏ ngay bên dưới. */
export function PasswordInput({
  id,
  value,
  onChange,
  onBlur,
  placeholder = "Nhập mật khẩu",
  autoComplete,
  disabled = false,
  error,
}: PasswordInputProps) {
  const [visible, setVisible] = useState(false);
  const errorId = `${id}-error`;

  return (
    <div className="space-y-1.5">
      <div className="relative">
        <input
          id={id}
          type={visible ? "text" : "password"}
          autoComplete={autoComplete}
          disabled={disabled}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          onBlur={onBlur}
          placeholder={placeholder}
          aria-invalid={Boolean(error)}
          aria-describedby={error ? errorId : undefined}
          className={`w-full rounded-xl border bg-canvas pl-3.5 pr-11 py-2.5 text-sm text-ink placeholder:text-ink-muted/70 transition-all duration-150 focus:outline-none focus:ring-2 disabled:bg-surface-container disabled:opacity-70 ${
            error
              ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
              : "border-line hover:border-ink/25 focus:border-brand focus:ring-brand/20"
          }`}
        />
        <button
          type="button"
          tabIndex={0}
          disabled={disabled}
          onClick={() => setVisible((prev) => !prev)}
          aria-label={visible ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          title={visible ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          className="absolute right-2 top-1/2 -translate-y-1/2 p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand/40"
        >
          {visible ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
        </button>
      </div>
      {error && (
        <p id={errorId} role="alert" className="text-xs text-rose-600 leading-relaxed">
          {error}
        </p>
      )}
    </div>
  );
}
