/**
 * Màn hình Đăng nhập vào PulseWiki AI.
 *
 * - Kiểm tra lỗi trực tiếp bên dưới từng trường (hiển thị đồng thời tất cả trường bỏ trống / sai định dạng).
 * - Hỗ trợ nút Ẩn / Hiện mật khẩu và ô chọn "Ghi nhớ đăng nhập cho lần sau".
 * - Giữ giao diện sạch chuẩn sản phẩm (không lộ tài khoản mẫu hay mã kỹ thuật nội bộ).
 */

import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { Info, Loader2, LogIn } from "lucide-react";
import { AuthLayout } from "../../layouts/AuthLayout";
import { useAuth } from "../../hooks/useAuth";
import { ApiError, getRememberedEmail } from "../../api/client";
import { validateEmail } from "../../utils/validation";
import { formatDateTimeVn } from "../../utils/format";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { PasswordInput } from "../../components/common/PasswordInput";

interface LoginFieldErrors {
  email?: string;
  password?: string;
}

/** Trang Đăng nhập vào Không gian làm việc PulseWiki AI. */
export function LoginPage() {
  const { login, sessionNotice, clearSessionNotice } = useAuth();
  const navigate = useNavigate();

  const savedEmail = getRememberedEmail();
  const [email, setEmail] = useState(savedEmail);
  const [password, setPassword] = useState("");
  const [rememberMe, setRememberMe] = useState<boolean>(Boolean(savedEmail));
  const [fieldErrors, setFieldErrors] = useState<LoginFieldErrors>({});
  const [serverError, setServerError] = useState<unknown>(null);
  const [submitting, setSubmitting] = useState(false);

  /** Kiểm tra đồng thời cả Email và Mật khẩu, hiển thị lỗi đỏ ngay dưới từng ô. */
  function validateAllFields(): boolean {
    const nextErrors: LoginFieldErrors = {};

    const emailErr = validateEmail(email);
    if (emailErr) {
      nextErrors.email = emailErr;
    }
    if (!password) {
      nextErrors.password = "Mật khẩu không được để trống.";
    }

    setFieldErrors(nextErrors);
    return Object.keys(nextErrors).length === 0;
  }

  /** Kiểm tra đơn lẻ khi rời khỏi trường Email (onBlur). */
  function handleEmailBlur() {
    const emailErr = validateEmail(email);
    setFieldErrors((prev) => ({ ...prev, email: emailErr ?? undefined }));
  }

  /** Kiểm tra đơn lẻ khi rời khỏi trường Mật khẩu (onBlur). */
  function handlePasswordBlur() {
    setFieldErrors((prev) => ({
      ...prev,
      password: !password ? "Mật khẩu không được để trống." : undefined,
    }));
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setServerError(null);
    clearSessionNotice();

    if (!validateAllFields()) {
      return;
    }

    setSubmitting(true);
    try {
      await login({ email: email.trim(), password }, rememberMe);
      navigate("/", { replace: true });
    } catch (err) {
      // Nếu tài khoản bị khóa tạm do nhập sai nhiều lần, hiển thị rõ mốc giờ mở khóa theo giờ Việt Nam
      if (err instanceof ApiError && err.error === "AUTH_ACCOUNT_LOCKED") {
        const details = err.getDetailObject();
        const lockedUntil =
          typeof details?.lockedUntil === "string"
            ? formatDateTimeVn(details.lockedUntil)
            : null;
        if (lockedUntil) {
          setServerError(
            new ApiError({
              timestamp: new Date().toISOString(),
              status: err.status,
              error: err.error,
              message: `${err.message} (Mở khóa sau: ${lockedUntil})`,
              details: err.details,
            })
          );
          return;
        }
      }
      setServerError(err);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthLayout
      title="Đăng nhập"
      subtitle="Sử dụng email công việc để truy cập kho tri thức nội bộ của tổ chức."
      footer={
        <div className="space-y-1.5 text-xs sm:text-sm">
          <p className="whitespace-nowrap">
            Chưa có không gian làm việc?{" "}
            <Link
              to="/register"
              className="font-semibold text-brand hover:text-brand-hover hover:underline transition-colors"
            >
              Tạo workspace ngay!
            </Link>
          </p>
          <p>
            Có mã mời công ty?{" "}
            <Link
              to="/join"
              className="font-semibold text-ai hover:underline transition-colors"
            >
              Xin gia nhập bằng mã mời
            </Link>
          </p>
        </div>
      }
    >
      {/* Thông báo khi phiên trước đó vừa hết hiệu lực */}
      {sessionNotice && (
        <div className="animate-pop-in rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-900 flex items-start gap-2.5">
          <Info className="w-4 h-4 text-amber-700 shrink-0 mt-0.5" />
          <span className="leading-relaxed">{sessionNotice}</span>
        </div>
      )}

      {/* Chỉ hiển thị hộp báo lỗi phía trên cho lỗi trả về từ máy chủ (sai thông tin, khóa tài khoản...) */}
      {serverError !== null && (
        <ErrorBanner error={serverError} onDismiss={() => setServerError(null)} />
      )}

      <form onSubmit={handleSubmit} className="space-y-4" noValidate>
        {/* Trường Email */}
        <div className="space-y-1.5">
          <label htmlFor="login-email" className="block text-xs font-medium text-ink">
            Email đăng nhập <span className="text-rose-600">*</span>
          </label>
          <input
            id="login-email"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(e) => {
              setEmail(e.target.value);
              if (fieldErrors.email) {
                setFieldErrors((prev) => ({ ...prev, email: undefined }));
              }
            }}
            onBlur={handleEmailBlur}
            aria-invalid={Boolean(fieldErrors.email)}
            aria-describedby={fieldErrors.email ? "login-email-error" : undefined}
            placeholder="ten@gmail.com hoặc ten@congty.vn"
            className={`w-full rounded-xl border bg-canvas px-3.5 py-2.5 text-sm text-ink placeholder:text-ink-muted/70 transition-all duration-150 focus:outline-none focus:ring-2 ${
              fieldErrors.email
                ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
                : "border-line hover:border-ink/25 focus:border-brand focus:ring-brand/20"
            }`}
          />
          {fieldErrors.email && (
            <p
              id="login-email-error"
              role="alert"
              className="text-xs text-rose-600 leading-relaxed"
            >
              {fieldErrors.email}
            </p>
          )}
        </div>

        {/* Trường Mật khẩu kèm nút Ẩn/Hiện */}
        <div className="space-y-1.5">
          <label htmlFor="login-password" className="block text-xs font-medium text-ink">
            Mật khẩu <span className="text-rose-600">*</span>
          </label>
          <PasswordInput
            id="login-password"
            value={password}
            onChange={(val) => {
              setPassword(val);
              if (fieldErrors.password) {
                setFieldErrors((prev) => ({ ...prev, password: undefined }));
              }
            }}
            onBlur={handlePasswordBlur}
            autoComplete="current-password"
            placeholder="Nhập mật khẩu của bạn"
            error={fieldErrors.password}
          />
        </div>

        {/* Ô tick Ghi nhớ đăng nhập cho lần sau */}
        <div className="flex items-center justify-between pt-0.5">
          <label className="inline-flex items-center gap-2 text-xs text-ink-muted hover:text-ink cursor-pointer select-none">
            <input
              type="checkbox"
              checked={rememberMe}
              onChange={(e) => setRememberMe(e.target.checked)}
              className="w-4 h-4 rounded border-line accent-brand cursor-pointer"
            />
            <span>Ghi nhớ đăng nhập cho lần sau</span>
          </label>
        </div>

        {/* Nút Đăng nhập */}
        <button
          type="submit"
          disabled={submitting}
          className="btn-editorial-primary w-full inline-flex items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 active:scale-[0.99] text-white font-semibold text-sm py-3 px-4 shadow-lg shadow-brand/25 transition-all duration-200 disabled:opacity-60"
        >
          {submitting ? (
            <Loader2 className="w-4 h-4 animate-spin" />
          ) : (
            <LogIn className="w-4 h-4" />
          )}
          <span>{submitting ? "Đang xác thực..." : "Đăng nhập"}</span>
        </button>
      </form>
    </AuthLayout>
  );
}
