/**
 * Biểu mẫu Đăng ký Không gian làm việc mới (mặc định gói FREE 10 GB).
 *
 * Dùng chung cho cả trang /register và trang Landing (/ khi chưa đăng nhập).
 * Bao gồm kiểm tra hợp lệ từng trường và bắt buộc tích chọn "Tôi đồng ý với Điều khoản dịch vụ của hệ thống".
 */

import { useState, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { Building2, Loader2, User, UserPlus } from "lucide-react";
import { useAuth } from "../../hooks/useAuth";
import type { WorkspaceType } from "../../types/auth.types";
import {
  validateEmail,
  validateFullName,
  validateOptionalSlug,
  validatePassword,
} from "../../utils/validation";
import { ErrorBanner } from "./../common/ErrorBanner";
import { PasswordInput } from "./../common/PasswordInput";

interface RegisterFieldErrors {
  fullName?: string;
  email?: string;
  password?: string;
  workspaceName?: string;
  workspaceSlug?: string;
  terms?: string;
}

interface RegisterWorkspaceFormProps {
  /** Tiền tố id để tránh trùng id HTML khi nhúng ở các trang khác nhau. */
  idPrefix?: string;
  /** Nhãn nút gửi biểu mẫu. */
  submitLabel?: string;
}

/** Form đăng ký không gian làm việc mới (tạo gói FREE mặc định). */
export function RegisterWorkspaceForm({
  idPrefix = "reg",
  submitLabel = "Tạo không gian làm việc miễn phí",
}: RegisterWorkspaceFormProps) {
  const { registerWorkspace } = useAuth();
  const navigate = useNavigate();

  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [workspaceName, setWorkspaceName] = useState("");
  const [workspaceSlug, setWorkspaceSlug] = useState("");
  const [workspaceType, setWorkspaceType] = useState<WorkspaceType>("ORGANIZATION");
  const [agreedToTerms, setAgreedToTerms] = useState(false);

  const [fieldErrors, setFieldErrors] = useState<RegisterFieldErrors>({});
  const [apiError, setApiError] = useState<unknown>(null);
  const [submitting, setSubmitting] = useState(false);

  function validateForm(): boolean {
    const nextErrors: RegisterFieldErrors = {};

    const nameErr = validateFullName(fullName);
    if (nameErr) nextErrors.fullName = nameErr;

    const emailErr = validateEmail(email);
    if (emailErr) nextErrors.email = emailErr;

    const pwdErr = validatePassword(password);
    if (pwdErr) nextErrors.password = pwdErr;

    const wsTrimmed = workspaceName.trim();
    if (!wsTrimmed) {
      nextErrors.workspaceName = "Tên không gian làm việc không được để trống.";
    } else if (wsTrimmed.length > 150) {
      nextErrors.workspaceName = "Tên không gian làm việc tối đa 150 ký tự.";
    }

    const slugErr = validateOptionalSlug(workspaceSlug);
    if (slugErr) nextErrors.workspaceSlug = slugErr;

    if (!agreedToTerms) {
      nextErrors.terms = "Bạn phải đồng ý với Điều khoản dịch vụ của hệ thống để đăng ký.";
    }

    setFieldErrors(nextErrors);
    return Object.keys(nextErrors).length === 0;
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setApiError(null);

    if (!validateForm()) {
      return;
    }

    setSubmitting(true);
    try {
      const res = await registerWorkspace({
        fullName: fullName.trim(),
        email: email.trim(),
        password,
        workspaceName: workspaceName.trim(),
        workspaceSlug: workspaceSlug.trim() ? workspaceSlug.trim().toLowerCase() : undefined,
        workspaceType,
      });

      navigate("/", {
        replace: true,
        state: { newlyRegisteredWorkspace: res.workspace },
      });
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
    <div className="space-y-4">
      {apiError !== null && (
        <ErrorBanner error={apiError} onDismiss={() => setApiError(null)} />
      )}

      <form onSubmit={handleSubmit} className="space-y-4" noValidate>
        {/* Loại không gian làm việc */}
        <div className="space-y-1.5">
          <label className="block text-xs font-medium text-ink">Loại không gian làm việc</label>
          <div className="grid grid-cols-2 gap-2.5">
            <button
              type="button"
              onClick={() => setWorkspaceType("ORGANIZATION")}
              className={`flex items-center gap-2 px-3 py-2.5 rounded-xl border text-left text-xs transition-all duration-150 ${
                workspaceType === "ORGANIZATION"
                  ? "border-brand bg-brand-soft/60 text-brand font-semibold shadow-sm"
                  : "border-line bg-canvas text-ink-muted hover:bg-sidebar hover:text-ink"
              }`}
            >
              <Building2 className="w-4 h-4 shrink-0" />
              <span>Công ty / Đội nhóm</span>
            </button>

            <button
              type="button"
              onClick={() => setWorkspaceType("PERSONAL")}
              className={`flex items-center gap-2 px-3 py-2.5 rounded-xl border text-left text-xs transition-all duration-150 ${
                workspaceType === "PERSONAL"
                  ? "border-brand bg-brand-soft/60 text-brand font-semibold shadow-sm"
                  : "border-line bg-canvas text-ink-muted hover:bg-sidebar hover:text-ink"
              }`}
            >
              <User className="w-4 h-4 shrink-0" />
              <span>Cá nhân</span>
            </button>
          </div>
        </div>

        {/* Họ và tên */}
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-fullname`} className="block text-xs font-medium text-ink">
            Họ và tên <span className="text-rose-600">*</span>
          </label>
          <input
            id={`${idPrefix}-fullname`}
            type="text"
            value={fullName}
            onChange={(e) => {
              setFullName(e.target.value);
              if (fieldErrors.fullName) {
                setFieldErrors((prev) => ({ ...prev, fullName: undefined }));
              }
            }}
            onBlur={() =>
              setFieldErrors((prev) => ({
                ...prev,
                fullName: validateFullName(fullName) ?? undefined,
              }))
            }
            placeholder="VD: Nguyễn Minh Quân"
            className={inputClass(fieldErrors.fullName)}
          />
          {fieldErrors.fullName && (
            <p role="alert" className="text-xs text-rose-600 leading-relaxed">
              {fieldErrors.fullName}
            </p>
          )}
        </div>

        {/* Email */}
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-email`} className="block text-xs font-medium text-ink">
            Email đăng nhập <span className="text-rose-600">*</span>
          </label>
          <input
            id={`${idPrefix}-email`}
            type="email"
            autoComplete="email"
            value={email}
            onChange={(e) => {
              setEmail(e.target.value);
              if (fieldErrors.email) {
                setFieldErrors((prev) => ({ ...prev, email: undefined }));
              }
            }}
            onBlur={() =>
              setFieldErrors((prev) => ({
                ...prev,
                email: validateEmail(email) ?? undefined,
              }))
            }
            placeholder="VD: nguyen.an@congty.vn"
            className={inputClass(fieldErrors.email)}
          />
          {fieldErrors.email && (
            <p role="alert" className="text-xs text-rose-600 leading-relaxed">
              {fieldErrors.email}
            </p>
          )}
        </div>

        {/* Mật khẩu */}
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-password`} className="block text-xs font-medium text-ink">
            Mật khẩu <span className="text-rose-600">*</span>
          </label>
          <PasswordInput
            id={`${idPrefix}-password`}
            value={password}
            onChange={(val) => {
              setPassword(val);
              if (fieldErrors.password) {
                setFieldErrors((prev) => ({ ...prev, password: undefined }));
              }
            }}
            onBlur={() =>
              setFieldErrors((prev) => ({
                ...prev,
                password: validatePassword(password) ?? undefined,
              }))
            }
            autoComplete="new-password"
            placeholder="Tối thiểu 8 ký tự"
            error={fieldErrors.password}
          />
        </div>

        {/* Tên Không gian làm việc */}
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-ws-name`} className="block text-xs font-medium text-ink">
            Tên công ty / Không gian làm việc <span className="text-rose-600">*</span>
          </label>
          <input
            id={`${idPrefix}-ws-name`}
            type="text"
            value={workspaceName}
            onChange={(e) => {
              setWorkspaceName(e.target.value);
              if (fieldErrors.workspaceName) {
                setFieldErrors((prev) => ({ ...prev, workspaceName: undefined }));
              }
            }}
            onBlur={() =>
              setFieldErrors((prev) => ({
                ...prev,
                workspaceName: !workspaceName.trim()
                  ? "Tên không gian làm việc không được để trống."
                  : undefined,
              }))
            }
            placeholder="VD: Công ty Công nghệ Ánh Dương"
            className={inputClass(fieldErrors.workspaceName)}
          />
          {fieldErrors.workspaceName && (
            <p role="alert" className="text-xs text-rose-600 leading-relaxed">
              {fieldErrors.workspaceName}
            </p>
          )}
        </div>

        {/* Định danh đường dẫn tùy chọn */}
        <div className="space-y-1.5">
          <label htmlFor={`${idPrefix}-ws-slug`} className="block text-xs font-medium text-ink">
            Tên định danh đường dẫn{" "}
            <span className="text-ink-muted font-normal">(tùy chọn — tự tạo nếu để trống)</span>
          </label>
          <input
            id={`${idPrefix}-ws-slug`}
            type="text"
            value={workspaceSlug}
            onChange={(e) => {
              setWorkspaceSlug(e.target.value);
              if (fieldErrors.workspaceSlug) {
                setFieldErrors((prev) => ({ ...prev, workspaceSlug: undefined }));
              }
            }}
            onBlur={() =>
              setFieldErrors((prev) => ({
                ...prev,
                workspaceSlug: validateOptionalSlug(workspaceSlug) ?? undefined,
              }))
            }
            placeholder="VD: anh-duong-tech"
            className={`${inputClass(fieldErrors.workspaceSlug)} font-mono`}
          />
          {fieldErrors.workspaceSlug && (
            <p role="alert" className="text-xs text-rose-600 leading-relaxed">
              {fieldErrors.workspaceSlug}
            </p>
          )}
        </div>

        {/* Ô tick đồng ý Điều khoản dịch vụ (bắt buộc) */}
        <div className="space-y-1 pt-1">
          <label
            htmlFor={`${idPrefix}-terms`}
            className="flex items-start gap-2.5 cursor-pointer select-none text-xs text-ink"
          >
            <input
              id={`${idPrefix}-terms`}
              type="checkbox"
              checked={agreedToTerms}
              onChange={(e) => {
                setAgreedToTerms(e.target.checked);
                if (e.target.checked && fieldErrors.terms) {
                  setFieldErrors((prev) => ({ ...prev, terms: undefined }));
                }
              }}
              className="mt-0.5 h-4 w-4 rounded border-line text-brand focus:ring-brand/30 accent-[#C85A3F] cursor-pointer shrink-0"
            />
            <span className="leading-relaxed">
              Tôi đồng ý với{" "}
              <span className="font-semibold text-brand">Điều khoản dịch vụ</span> của hệ thống{" "}
              <span className="text-rose-600">*</span>
            </span>
          </label>
          {fieldErrors.terms && (
            <p role="alert" className="text-xs text-rose-600 leading-relaxed pl-6">
              {fieldErrors.terms}
            </p>
          )}
        </div>

        <button
          type="submit"
          disabled={submitting}
          className="btn-editorial-primary w-full inline-flex items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 disabled:opacity-60 text-white text-sm font-semibold py-3 px-4 shadow-md shadow-brand/20 transition-all duration-150 cursor-pointer"
        >
          {submitting ? (
            <>
              <Loader2 className="w-4 h-4 animate-spin" />
              <span>Đang khởi tạo không gian làm việc...</span>
            </>
          ) : (
            <>
              <UserPlus className="w-4 h-4" />
              <span>{submitLabel}</span>
            </>
          )}
        </button>
      </form>
    </div>
  );
}
