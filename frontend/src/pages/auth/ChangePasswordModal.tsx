/**
 * Hộp thoại Đổi mật khẩu dành cho người dùng đang đăng nhập.
 *
 * - Hỗ trợ ẩn/hiện mật khẩu cho cả 3 ô và hiển thị lỗi đỏ trực tiếp bên dưới từng trường.
 * - Sau khi đổi mật khẩu thành công, toàn bộ phiên đăng nhập cũ được thu hồi an toàn và chuyển về Đăng nhập.
 */

import { useEffect, useState, type FormEvent } from "react";
import { KeyRound, Loader2, X, CheckCircle2 } from "lucide-react";
import { changePasswordApi } from "../../api/auth.api";
import { validatePassword } from "../../utils/validation";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { PasswordInput } from "../../components/common/PasswordInput";

interface ChangePasswordModalProps {
  open: boolean;
  onClose: () => void;
  onSuccessLogout: (noticeMessage: string) => void;
}

interface PasswordFieldErrors {
  currentPassword?: string;
  newPassword?: string;
  confirmPassword?: string;
}

/** Modal đổi mật khẩu kích hoạt từ menu hồ sơ người dùng trên Header. */
export function ChangePasswordModal({
  open,
  onClose,
  onSuccessLogout,
}: ChangePasswordModalProps) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [fieldErrors, setFieldErrors] = useState<PasswordFieldErrors>({});
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<unknown>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);

  // Đóng nhanh bằng phím Esc
  useEffect(() => {
    if (!open) return;
    const handleEsc = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        resetAndClose();
      }
    };
    window.addEventListener("keydown", handleEsc);
    return () => window.removeEventListener("keydown", handleEsc);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  if (!open) return null;

  function resetAndClose() {
    setCurrentPassword("");
    setNewPassword("");
    setConfirmPassword("");
    setFieldErrors({});
    setServerError(null);
    setSuccessMsg(null);
    onClose();
  }

  function validateAll(): boolean {
    const next: PasswordFieldErrors = {};

    if (!currentPassword) {
      next.currentPassword = "Vui lòng nhập mật khẩu hiện tại.";
    }

    const pwdError = validatePassword(newPassword);
    if (pwdError) {
      next.newPassword = pwdError;
    } else if (newPassword && currentPassword && newPassword === currentPassword) {
      next.newPassword = "Mật khẩu mới phải khác mật khẩu hiện tại.";
    }

    if (!confirmPassword) {
      next.confirmPassword = "Vui lòng nhập lại mật khẩu mới để xác nhận.";
    } else if (newPassword && confirmPassword !== newPassword) {
      next.confirmPassword = "Mật khẩu xác nhận không khớp với mật khẩu mới.";
    }

    setFieldErrors(next);
    return Object.keys(next).length === 0;
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setServerError(null);

    if (!validateAll()) {
      return;
    }

    setSubmitting(true);
    try {
      await changePasswordApi({ currentPassword, newPassword });
      setSuccessMsg(
        "Đổi mật khẩu thành công! Đang đăng xuất an toàn để bạn đăng nhập bằng mật khẩu mới..."
      );
      setTimeout(() => {
        resetAndClose();
        onSuccessLogout(
          "Đổi mật khẩu thành công. Toàn bộ phiên đăng nhập trước đó đã được đăng xuất — vui lòng đăng nhập lại bằng mật khẩu mới."
        );
      }, 1200);
    } catch (err) {
      setServerError(err);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
      onClick={resetAndClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="change-password-title"
        className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
        <div className="flex items-center justify-between px-6 py-4 border-b border-line">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-xl bg-brand-soft text-brand flex items-center justify-center">
              <KeyRound className="w-4 h-4" />
            </div>
            <div>
              <h2 id="change-password-title" className="text-base font-semibold text-ink">
                Đổi mật khẩu
              </h2>
              <p className="text-xs text-ink-muted">
                Các thiết bị đã đăng nhập trước đó sẽ tự động đăng xuất
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={resetAndClose}
            className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
            aria-label="Đóng hộp thoại đổi mật khẩu"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-6 space-y-4" noValidate>
          {serverError !== null && (
            <ErrorBanner error={serverError} onDismiss={() => setServerError(null)} />
          )}

          {successMsg && (
            <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800 flex items-start gap-2.5">
              <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
              <span>{successMsg}</span>
            </div>
          )}

          <div className="space-y-1.5">
            <label htmlFor="pwd-current" className="block text-xs font-medium text-ink">
              Mật khẩu hiện tại <span className="text-rose-600">*</span>
            </label>
            <PasswordInput
              id="pwd-current"
              value={currentPassword}
              onChange={(val) => {
                setCurrentPassword(val);
                if (fieldErrors.currentPassword) {
                  setFieldErrors((prev) => ({ ...prev, currentPassword: undefined }));
                }
              }}
              disabled={submitting || Boolean(successMsg)}
              placeholder="Nhập mật khẩu đang dùng"
              autoComplete="current-password"
              error={fieldErrors.currentPassword}
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="pwd-new" className="block text-xs font-medium text-ink">
              Mật khẩu mới <span className="text-rose-600">*</span>{" "}
              <span className="text-ink-muted font-normal">(tối thiểu 8 ký tự)</span>
            </label>
            <PasswordInput
              id="pwd-new"
              value={newPassword}
              onChange={(val) => {
                setNewPassword(val);
                if (fieldErrors.newPassword) {
                  setFieldErrors((prev) => ({ ...prev, newPassword: undefined }));
                }
              }}
              disabled={submitting || Boolean(successMsg)}
              placeholder="Nhập mật khẩu mới"
              autoComplete="new-password"
              error={fieldErrors.newPassword}
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="pwd-confirm" className="block text-xs font-medium text-ink">
              Xác nhận mật khẩu mới <span className="text-rose-600">*</span>
            </label>
            <PasswordInput
              id="pwd-confirm"
              value={confirmPassword}
              onChange={(val) => {
                setConfirmPassword(val);
                if (fieldErrors.confirmPassword) {
                  setFieldErrors((prev) => ({ ...prev, confirmPassword: undefined }));
                }
              }}
              disabled={submitting || Boolean(successMsg)}
              placeholder="Nhập lại mật khẩu mới"
              autoComplete="new-password"
              error={fieldErrors.confirmPassword}
            />
          </div>

          <div className="flex items-center justify-end gap-2.5 pt-2">
            <button
              type="button"
              onClick={resetAndClose}
              disabled={submitting}
              className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting || Boolean(successMsg)}
              className="btn-editorial-primary inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-gradient-to-r from-brand to-brand-hover hover:brightness-105 text-white text-sm font-semibold shadow-md shadow-brand/20 transition-all disabled:opacity-60"
            >
              {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
              <span>Cập nhật mật khẩu</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
