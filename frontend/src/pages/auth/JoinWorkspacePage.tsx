/**
 * Trang Xin gia nhập Không gian làm việc bằng Mã mời công ty (/join) (KAN-170 / UC-00).
 */

import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { CheckCircle2, KeyRound, Loader2, Send } from "lucide-react";
import { submitJoinRequestApi } from "../../api/org.api";
import { AuthLayout } from "../../layouts/AuthLayout";
import {
  validateEmail,
  validateFullName,
  validatePassword,
} from "../../utils/validation";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { PasswordInput } from "../../components/common/PasswordInput";

interface JoinFieldErrors {
  inviteCode?: string;
  fullName?: string;
  email?: string;
  password?: string;
}

/** Trang công khai cho nhân viên mới nhập mã mời gửi yêu cầu gia nhập công ty. */
export function JoinWorkspacePage() {
  const [inviteCode, setInviteCode] = useState("");
  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [note, setNote] = useState("");

  const [fieldErrors, setFieldErrors] = useState<JoinFieldErrors>({});
  const [apiError, setApiError] = useState<unknown>(null);
  const [submitting, setSubmitting] = useState(false);
  const [submittedOrgName, setSubmittedOrgName] = useState<string | null>(null);

  function validateForm(): boolean {
    const next: JoinFieldErrors = {};
    if (!inviteCode.trim()) {
      next.inviteCode = "Vui lòng nhập mã mời do quản trị viên công ty cung cấp.";
    }
    const nameErr = validateFullName(fullName);
    if (nameErr) next.fullName = nameErr;

    const emailErr = validateEmail(email);
    if (emailErr) next.email = emailErr;

    const pwdErr = validatePassword(password);
    if (pwdErr) next.password = pwdErr;

    setFieldErrors(next);
    return Object.keys(next).length === 0;
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setApiError(null);
    if (!validateForm()) return;

    setSubmitting(true);
    try {
      const res = await submitJoinRequestApi({
        inviteCode: inviteCode.trim(),
        fullName: fullName.trim(),
        email: email.trim(),
        password,
        note: note.trim() ? note.trim() : undefined,
      });
      setSubmittedOrgName(res.orgName || "công ty");
    } catch (err) {
      setApiError(err);
    } finally {
      setSubmitting(false);
    }
  }

  function inputClass(hasError?: string) {
    return `w-full rounded-xl border bg-canvas px-3.5 py-2.5 text-sm text-ink placeholder:text-ink-muted/70 transition-all duration-150 focus:outline-none focus:ring-2 ${
      hasError
        ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
        : "border-line hover:border-ink/25 focus:border-brand focus:ring-brand/20"
    }`;
  }

  return (
    <AuthLayout
      title="Gia nhập công ty bằng mã mời"
      subtitle="Nhập mã mời nội bộ để gửi yêu cầu tham gia không gian làm việc."
      footer={
        <p className="text-xs sm:text-sm">
          Đã được duyệt tài khoản?{" "}
          <Link
            to="/login"
            className="font-semibold text-brand hover:text-brand-hover hover:underline"
          >
            Đăng nhập ngay!
          </Link>
        </p>
      }
    >
      {submittedOrgName ? (
        <div className="space-y-4 text-center py-4 animate-pop-in">
          <div className="w-12 h-12 rounded-2xl bg-emerald-50 text-emerald-600 flex items-center justify-center mx-auto">
            <CheckCircle2 className="w-6 h-6" />
          </div>
          <div className="space-y-1.5">
            <h2 className="text-lg font-bold text-ink">Đã gửi yêu cầu gia nhập!</h2>
            <p className="text-xs sm:text-sm text-ink-muted leading-relaxed">
              Yêu cầu của bạn đã được gửi tới Quản trị viên của{" "}
              <strong className="text-ink">{submittedOrgName}</strong>. Sau khi được phê duyệt,
              bạn có thể đăng nhập bằng email và mật khẩu vừa đăng ký.
            </p>
          </div>
          <Link
            to="/login"
            className="inline-flex items-center justify-center px-5 py-2.5 rounded-xl bg-brand text-white text-sm font-semibold hover:bg-brand-hover transition-colors"
          >
            Quay về trang Đăng nhập
          </Link>
        </div>
      ) : (
        <div className="space-y-4">
          {apiError !== null && (
            <ErrorBanner error={apiError} onDismiss={() => setApiError(null)} />
          )}

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <div className="space-y-1.5">
              <label htmlFor="join-code" className="block text-xs font-medium text-ink">
                Mã mời công ty <span className="text-rose-600">*</span>
              </label>
              <div className="relative">
                <KeyRound className="w-4 h-4 text-ink-muted absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                <input
                  id="join-code"
                  type="text"
                  value={inviteCode}
                  onChange={(e) => {
                    setInviteCode(e.target.value.toUpperCase());
                    if (fieldErrors.inviteCode) {
                      setFieldErrors((p) => ({ ...p, inviteCode: undefined }));
                    }
                  }}
                  placeholder="VD: ALPHA2026"
                  className={`${inputClass(fieldErrors.inviteCode)} pl-10 font-mono uppercase`}
                />
              </div>
              {fieldErrors.inviteCode && (
                <p role="alert" className="text-xs text-rose-600">
                  {fieldErrors.inviteCode}
                </p>
              )}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="join-fullname" className="block text-xs font-medium text-ink">
                Họ và tên <span className="text-rose-600">*</span>
              </label>
              <input
                id="join-fullname"
                type="text"
                value={fullName}
                onChange={(e) => {
                  setFullName(e.target.value);
                  if (fieldErrors.fullName) {
                    setFieldErrors((p) => ({ ...p, fullName: undefined }));
                  }
                }}
                placeholder="VD: Lê Minh Anh"
                className={inputClass(fieldErrors.fullName)}
              />
              {fieldErrors.fullName && (
                <p role="alert" className="text-xs text-rose-600">
                  {fieldErrors.fullName}
                </p>
              )}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="join-email" className="block text-xs font-medium text-ink">
                Email đăng nhập <span className="text-rose-600">*</span>
              </label>
              <input
                id="join-email"
                type="email"
                value={email}
                onChange={(e) => {
                  setEmail(e.target.value);
                  if (fieldErrors.email) {
                    setFieldErrors((p) => ({ ...p, email: undefined }));
                  }
                }}
                placeholder="ten@gmail.com hoặc ten@congty.vn"
                className={inputClass(fieldErrors.email)}
              />
              {fieldErrors.email && (
                <p role="alert" className="text-xs text-rose-600">
                  {fieldErrors.email}
                </p>
              )}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="join-password" className="block text-xs font-medium text-ink">
                Mật khẩu mong muốn <span className="text-rose-600">*</span>
              </label>
              <PasswordInput
                id="join-password"
                value={password}
                onChange={(val) => {
                  setPassword(val);
                  if (fieldErrors.password) {
                    setFieldErrors((p) => ({ ...p, password: undefined }));
                  }
                }}
                placeholder="Tối thiểu 8 ký tự"
                error={fieldErrors.password}
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="join-note" className="block text-xs font-medium text-ink">
                Ghi chú cho quản trị viên <span className="text-ink-muted font-normal">(tùy chọn)</span>
              </label>
              <input
                id="join-note"
                type="text"
                maxLength={500}
                value={note}
                onChange={(e) => setNote(e.target.value)}
                placeholder="VD: Nhân viên mới phòng Sản phẩm & Kỹ thuật"
                className={inputClass()}
              />
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="btn-editorial-primary w-full inline-flex items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white font-semibold text-sm py-3 px-4 shadow-md shadow-brand/20 disabled:opacity-60 transition-all"
            >
              {submitting ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Send className="w-4 h-4" />
              )}
              <span>{submitting ? "Đang gửi yêu cầu..." : "Gửi yêu cầu gia nhập"}</span>
            </button>
          </form>
        </div>
      )}
    </AuthLayout>
  );
}
