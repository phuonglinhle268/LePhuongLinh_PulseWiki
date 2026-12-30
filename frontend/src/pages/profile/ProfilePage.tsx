/**
 * Trang Hồ sơ Cá nhân (/profile) cho tất cả 5 vai trò (KAN-162).
 *
 * Cho phép người dùng:
 * - Xem thông tin tài khoản, tổ chức, vai trò, phòng ban trực thuộc và ngày tham gia.
 * - Thay đổi ảnh đại diện (tải ảnh từ máy hoặc gắn link URL) và cập nhật họ tên hiển thị.
 * - Mở hộp thoại Đổi mật khẩu.
 * - Thu hồi toàn bộ phiên đăng nhập trên mọi thiết bị (tăng token_version + 1).
 */

import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import {
  Building2,
  Calendar,
  Camera,
  CheckCircle2,
  FolderKanban,
  KeyRound,
  Link2,
  Loader2,
  LogOut,
  Mail,
  Save,
  ShieldAlert,
  Trash2,
  UserCheck,
  X,
} from "lucide-react";
import {
  getProfileApi,
  revokeAllSessionsApi,
  updateProfileApi,
  uploadAvatarApi,
} from "../../api/profile.api";
import { useAuth } from "../../hooks/useAuth";
import type { ProfileDetails } from "../../types/profile.types";
import { formatDateVn, getInitials, ROLE_LABELS } from "../../utils/format";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import { ToastPortal } from "../../components/common/ToastPortal";
import { ChangePasswordModal } from "../auth/ChangePasswordModal";

const MAX_AVATAR_BYTES = 2 * 1024 * 1024;
const ALLOWED_AVATAR_TYPES = ["image/png", "image/jpeg", "image/webp"];

/** Trang quản lý hồ sơ cá nhân của người dùng đang đăng nhập. */
export function ProfilePage() {
  const { updateUserProfile, logout } = useAuth();
  const navigate = useNavigate();
  const fileInputRef = useRef<HTMLInputElement>(null);

  const [profile, setProfile] = useState<ProfileDetails | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);

  const [fullNameInput, setFullNameInput] = useState("");
  const [avatarUrlInput, setAvatarUrlInput] = useState("");
  const [avatarImgBroken, setAvatarImgBroken] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [savingProfile, setSavingProfile] = useState(false);
  const [uploadingAvatar, setUploadingAvatar] = useState(false);
  const [saveError, setSaveError] = useState<unknown>(null);

  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const [changePwdOpen, setChangePwdOpen] = useState(false);
  const [confirmRevokeOpen, setConfirmRevokeOpen] = useState(false);
  const [revoking, setRevoking] = useState(false);
  const [revokeError, setRevokeError] = useState<unknown>(null);

  async function fetchProfile() {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await getProfileApi();
      setProfile(data);
      setFullNameInput(data.fullName);
      setAvatarUrlInput(data.avatarUrl ?? "");
      setAvatarImgBroken(false);
    } catch (err) {
      setLoadError(err);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void fetchProfile();
  }, []);

  useEffect(() => {
    if (!toastMsg) return;
    const timer = window.setTimeout(() => setToastMsg(null), 4000);
    return () => window.clearTimeout(timer);
  }, [toastMsg]);

  async function handleSaveProfile(event: FormEvent) {
    event.preventDefault();
    setSaveError(null);

    const normalizedName = fullNameInput.trim().replace(/\s+/g, " ");
    if (normalizedName.length < 2 || normalizedName.length > 150) {
      setFormError("Họ và tên phải từ 2 đến 150 ký tự.");
      return;
    }

    const trimmedAvatar = avatarUrlInput.trim();
    if (trimmedAvatar) {
      const lower = trimmedAvatar.toLowerCase();
      const validHttp = lower.startsWith("https://") || lower.startsWith("http://");
      const validInternal = trimmedAvatar.startsWith("/api/v1/profile/avatar/");
      if (!validHttp && !validInternal) {
        setFormError("Đường dẫn ảnh đại diện phải bắt đầu bằng http:// hoặc https://.");
        return;
      }
    }

    setFormError(null);
    setSavingProfile(true);
    try {
      const updated = await updateProfileApi({
        fullName: normalizedName,
        avatarUrl: trimmedAvatar,
      });
      setProfile(updated);
      setFullNameInput(updated.fullName);
      setAvatarUrlInput(updated.avatarUrl ?? "");
      setAvatarImgBroken(false);
      updateUserProfile({
        fullName: updated.fullName,
        avatarUrl: updated.avatarUrl,
      });
      setToastMsg("Đã cập nhật thông tin cá nhân thành công.");
    } catch (err) {
      setSaveError(err);
    } finally {
      setSavingProfile(false);
    }
  }

  async function handleAvatarFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;

    setSaveError(null);
    if (!ALLOWED_AVATAR_TYPES.includes(file.type)) {
      setFormError("Chỉ hỗ trợ tệp ảnh PNG, JPEG hoặc WEBP.");
      return;
    }
    if (file.size > MAX_AVATAR_BYTES) {
      setFormError("Kích thước ảnh đại diện tối đa là 2MB.");
      return;
    }

    setFormError(null);
    setUploadingAvatar(true);
    try {
      const updated = await uploadAvatarApi(file);
      setProfile(updated);
      setAvatarUrlInput(updated.avatarUrl ?? "");
      setAvatarImgBroken(false);
      updateUserProfile({
        fullName: updated.fullName,
        avatarUrl: updated.avatarUrl,
      });
      setToastMsg("Đã tải lên ảnh đại diện mới.");
    } catch (err) {
      setSaveError(err);
    } finally {
      setUploadingAvatar(false);
    }
  }

  async function handleClearAvatar() {
    if (!profile) return;
    setSaveError(null);
    setFormError(null);
    setSavingProfile(true);
    try {
      const updated = await updateProfileApi({
        fullName: profile.fullName,
        avatarUrl: "",
      });
      setProfile(updated);
      setAvatarUrlInput("");
      setAvatarImgBroken(false);
      updateUserProfile({ avatarUrl: null });
      setToastMsg("Đã gỡ ảnh đại diện.");
    } catch (err) {
      setSaveError(err);
    } finally {
      setSavingProfile(false);
    }
  }

  async function handleConfirmRevokeSessions() {
    setRevokeError(null);
    setRevoking(true);
    try {
      await revokeAllSessionsApi();
      setConfirmRevokeOpen(false);
      logout(
        "Đã thu hồi toàn bộ phiên đăng nhập trên mọi thiết bị. Vui lòng đăng nhập lại."
      );
      navigate("/login", { replace: true });
    } catch (err) {
      setRevokeError(err);
    } finally {
      setRevoking(false);
    }
  }

  if (loading) {
    return <LoadingState message="Đang tải thông tin hồ sơ cá nhân..." />;
  }

  if (loadError || !profile) {
    return (
      <div className="space-y-4">
        <ErrorBanner
          error={loadError}
          title="Không thể tải thông tin hồ sơ cá nhân"
        />
        <button
          type="button"
          onClick={() => void fetchProfile()}
          className="px-4 py-2 rounded-xl bg-brand text-white text-sm font-medium hover:bg-brand-hover transition-colors"
        >
          Thử lại
        </button>
      </div>
    );
  }

  const normalizedCurrentName = fullNameInput.trim().replace(/\s+/g, " ");
  const normalizedCurrentAvatar = avatarUrlInput.trim();
  const isUnchanged =
    normalizedCurrentName === profile.fullName &&
    normalizedCurrentAvatar === (profile.avatarUrl ?? "");

  const previewAvatar = normalizedCurrentAvatar || null;

  return (
    <div className="space-y-6">
      {toastMsg && (
        <ToastPortal>
          <div
            role="status"
            className="pointer-events-auto flex items-center gap-2.5 px-4 py-3 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900 shadow-lg text-sm font-medium"
          >
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>{toastMsg}</span>
          </div>
        </ToastPortal>
      )}

      {/* Phần đầu trang: Tóm tắt tài khoản */}
      <div className="rounded-2xl bg-canvas border border-line p-6 shadow-[0_2px_12px_-4px_rgba(28,25,23,0.06)]">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-4 min-w-0">
            {profile.avatarUrl && !avatarImgBroken ? (
              <img
                src={profile.avatarUrl}
                alt={profile.fullName}
                onError={() => setAvatarImgBroken(true)}
                className="w-14 h-14 rounded-2xl object-cover border border-line shadow-sm shrink-0"
              />
            ) : (
              <div className="w-14 h-14 rounded-2xl bg-brand text-white flex items-center justify-center text-lg font-bold shadow-sm shrink-0">
                {getInitials(profile.fullName)}
              </div>
            )}
            <div className="min-w-0">
              <h1 className="text-xl font-bold text-ink truncate">
                {profile.fullName}
              </h1>
              <div className="flex flex-wrap items-center gap-2 mt-1 text-sm text-ink-muted">
                <span className="inline-flex items-center gap-1.5 truncate">
                  <Mail className="w-3.5 h-3.5 shrink-0" />
                  {profile.email}
                </span>
              </div>
              <div className="flex flex-wrap items-center gap-2 mt-2.5">
                <StatusBadge variant="brand">
                  {ROLE_LABELS[profile.role]}
                </StatusBadge>
                <StatusBadge variant="success">Đang hoạt động</StatusBadge>
              </div>
            </div>
          </div>

          <div className="text-xs text-ink-muted flex items-center gap-1.5 shrink-0">
            <Calendar className="w-3.5 h-3.5" />
            <span>Tham gia: {formatDateVn(profile.createdAt)}</span>
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Khối 1: Cập nhật Ảnh đại diện & Họ và tên */}
        <section className="rounded-2xl bg-canvas border border-line p-6 shadow-[0_2px_12px_-4px_rgba(28,25,23,0.06)] space-y-4">
          <div>
            <h2 className="text-base font-semibold text-ink">
              Thông tin hiển thị
            </h2>
            <p className="text-xs text-ink-muted mt-0.5">
              Cập nhật ảnh đại diện và họ tên hiển thị của bạn.
            </p>
          </div>

          {saveError != null && (
            <ErrorBanner
              error={saveError}
              title="Không thể cập nhật thông tin cá nhân"
            />
          )}

          {/* Khu vực đổi ảnh đại diện */}
          <div className="p-3.5 rounded-xl bg-sidebar/60 border border-line/80 space-y-3">
            <div className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-3 min-w-0">
                {previewAvatar && !avatarImgBroken ? (
                  <img
                    src={previewAvatar}
                    alt="Xem trước ảnh đại diện"
                    onError={() => setAvatarImgBroken(true)}
                    className="w-11 h-11 rounded-xl object-cover border border-line shrink-0"
                  />
                ) : (
                  <div className="w-11 h-11 rounded-xl bg-brand-soft text-brand flex items-center justify-center text-sm font-bold shrink-0">
                    {getInitials(profile.fullName)}
                  </div>
                )}
                <div className="min-w-0">
                  <div className="text-xs font-medium text-ink">Ảnh đại diện</div>
                  <div className="text-[11px] text-ink-muted">
                    PNG, JPEG, WEBP (tối đa 2MB) hoặc gắn link ảnh
                  </div>
                </div>
              </div>

              <div className="flex items-center gap-2 shrink-0">
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={handleAvatarFileChange}
                  className="hidden"
                />
                <button
                  type="button"
                  disabled={uploadingAvatar || savingProfile}
                  onClick={() => fileInputRef.current?.click()}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-line bg-canvas text-xs font-medium text-ink hover:bg-sidebar disabled:opacity-50 transition-colors"
                >
                  {uploadingAvatar ? (
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  ) : (
                    <Camera className="w-3.5 h-3.5 text-ink-muted" />
                  )}
                  <span>Chọn từ máy</span>
                </button>

                {profile.avatarUrl && (
                  <button
                    type="button"
                    disabled={savingProfile || uploadingAvatar}
                    onClick={() => void handleClearAvatar()}
                    title="Gỡ ảnh đại diện"
                    className="p-1.5 rounded-lg border border-line bg-canvas text-rose-600 hover:bg-rose-50 disabled:opacity-50 transition-colors"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>
            </div>

            <div>
              <label
                htmlFor="profile-avatar-url"
                className="flex items-center gap-1.5 text-[11px] font-medium text-ink-muted mb-1"
              >
                <Link2 className="w-3 h-3" />
                <span>Hoặc gắn đường dẫn ảnh (URL)</span>
              </label>
              <input
                id="profile-avatar-url"
                type="url"
                value={avatarUrlInput}
                onChange={(e) => {
                  setAvatarUrlInput(e.target.value);
                  setAvatarImgBroken(false);
                  if (formError) setFormError(null);
                }}
                maxLength={1000}
                placeholder="https://example.com/avatar.png"
                className="w-full px-3 py-2 rounded-xl bg-canvas border border-line text-xs text-ink focus:outline-none focus:border-brand focus:ring-2 focus:ring-brand/20 transition-all"
              />
            </div>
          </div>

          <form onSubmit={handleSaveProfile} className="space-y-4">
            <div>
              <label
                htmlFor="profile-email"
                className="block text-xs font-medium text-ink-muted mb-1.5"
              >
                Email đăng nhập
              </label>
              <input
                id="profile-email"
                type="email"
                value={profile.email}
                disabled
                className="w-full px-3.5 py-2.5 rounded-xl bg-sidebar border border-line text-sm text-ink-muted cursor-not-allowed"
              />
            </div>

            <div>
              <label
                htmlFor="profile-fullname"
                className="block text-xs font-medium text-ink mb-1.5"
              >
                Họ và tên
              </label>
              <input
                id="profile-fullname"
                type="text"
                value={fullNameInput}
                onChange={(e) => {
                  setFullNameInput(e.target.value);
                  if (formError) setFormError(null);
                }}
                maxLength={150}
                placeholder="Nhập họ và tên đầy đủ"
                className={`w-full px-3.5 py-2.5 rounded-xl bg-canvas border text-sm text-ink focus:outline-none focus:ring-2 transition-all ${
                  formError
                    ? "border-rose-400 focus:ring-rose-200"
                    : "border-line focus:border-brand focus:ring-brand/20"
                }`}
              />
              {formError && (
                <p className="mt-1.5 text-xs text-rose-600">{formError}</p>
              )}
            </div>

            <div className="pt-1 flex justify-end">
              <button
                type="submit"
                disabled={savingProfile || uploadingAvatar || isUnchanged}
                className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-brand text-white text-sm font-medium hover:bg-brand-hover disabled:opacity-50 disabled:cursor-not-allowed transition-colors"
              >
                {savingProfile ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Save className="w-4 h-4" />
                )}
                <span>Lưu thay đổi</span>
              </button>
            </div>
          </form>
        </section>

        {/* Khối 2: Tổ chức & Phòng ban */}
        <section className="rounded-2xl bg-canvas border border-line p-6 shadow-[0_2px_12px_-4px_rgba(28,25,23,0.06)] space-y-4">
          <div>
            <h2 className="text-base font-semibold text-ink">
              Tổ chức &amp; Quyền hạn
            </h2>
            <p className="text-xs text-ink-muted mt-0.5">
              Phạm vi công ty và các phòng ban bạn đang tham gia.
            </p>
          </div>

          <div className="space-y-3 text-sm">
            <div className="flex items-start gap-3 p-3.5 rounded-xl bg-sidebar/70 border border-line/80">
              <Building2 className="w-4 h-4 text-brand mt-0.5 shrink-0" />
              <div className="min-w-0">
                <div className="text-xs text-ink-muted">Không gian làm việc</div>
                <div className="font-medium text-ink mt-0.5">
                  {profile.orgName ?? "Nền tảng PulseWiki (Quản trị hệ thống)"}
                </div>
                {profile.orgSlug && (
                  <div className="text-xs font-mono text-ink-muted mt-0.5">
                    {profile.orgSlug}
                  </div>
                )}
              </div>
            </div>

            <div className="flex items-start gap-3 p-3.5 rounded-xl bg-sidebar/70 border border-line/80">
              <UserCheck className="w-4 h-4 text-ai mt-0.5 shrink-0" />
              <div className="min-w-0">
                <div className="text-xs text-ink-muted">Vai trò RBAC</div>
                <div className="font-medium text-ink mt-0.5">
                  {ROLE_LABELS[profile.role]}
                </div>
              </div>
            </div>

            <div className="flex items-start gap-3 p-3.5 rounded-xl bg-sidebar/70 border border-line/80">
              <FolderKanban className="w-4 h-4 text-ink-muted mt-0.5 shrink-0" />
              <div className="min-w-0 flex-1">
                <div className="text-xs text-ink-muted">
                  Phòng ban trực thuộc ({profile.departments.length})
                </div>
                {profile.departments.length === 0 ? (
                  <div className="text-xs text-ink-muted mt-1">
                    {profile.role === "SYSTEM_ADMIN"
                      ? "Tài khoản cấp nền tảng không thuộc phòng ban của công ty nào."
                      : "Chưa được gán vào phòng ban cụ thể."}
                  </div>
                ) : (
                  <div className="flex flex-wrap gap-1.5 mt-2">
                    {profile.departments.map((dept) => (
                      <span
                        key={dept.id}
                        className="px-2.5 py-1 rounded-lg bg-canvas border border-line text-xs font-medium text-ink"
                      >
                        {dept.name}
                      </span>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        </section>
      </div>

      {/* Khối 3: Bảo mật & Phiên đăng nhập */}
      <section className="rounded-2xl bg-canvas border border-line p-6 shadow-[0_2px_12px_-4px_rgba(28,25,23,0.06)] space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-semibold text-ink">
              Bảo mật &amp; Phiên đăng nhập
            </h2>
            <p className="text-xs text-ink-muted mt-0.5">
              Quản lý mật khẩu và thu hồi toàn bộ phiên đăng nhập trên các thiết bị khác.
            </p>
          </div>
          <span className="text-xs font-mono px-2.5 py-1 rounded-lg bg-sidebar border border-line text-ink-muted self-start sm:self-auto">
            Token version: v{profile.tokenVersion}
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-3 pt-1">
          <button
            type="button"
            onClick={() => setChangePwdOpen(true)}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl border border-line bg-canvas text-sm font-medium text-ink hover:bg-sidebar transition-colors"
          >
            <KeyRound className="w-4 h-4 text-ink-muted" />
            <span>Đổi mật khẩu</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setRevokeError(null);
              setConfirmRevokeOpen(true);
            }}
            className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl border border-rose-200 bg-rose-50 text-sm font-medium text-rose-700 hover:bg-rose-100 transition-colors"
          >
            <LogOut className="w-4 h-4" />
            <span>Đăng xuất khỏi tất cả thiết bị khác</span>
          </button>
        </div>
      </section>

      {/* Modal Đổi mật khẩu */}
      <ChangePasswordModal
        open={changePwdOpen}
        onClose={() => setChangePwdOpen(false)}
        onSuccessLogout={(notice) => {
          logout(notice);
          navigate("/login", { replace: true });
        }}
      />

      {/* Modal xác nhận thu hồi toàn bộ phiên */}
      {confirmRevokeOpen && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => !revoking && setConfirmRevokeOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="revoke-sessions-title"
            className="animate-pop-in w-full max-w-md rounded-2xl bg-canvas border border-line shadow-2xl p-6 space-y-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-rose-50 text-rose-600 flex items-center justify-center shrink-0">
                  <ShieldAlert className="w-5 h-5" />
                </div>
                <div>
                  <h3
                    id="revoke-sessions-title"
                    className="text-base font-semibold text-ink"
                  >
                    Thu hồi toàn bộ phiên đăng nhập?
                  </h3>
                  <p className="text-xs text-ink-muted mt-0.5">
                    Mọi thiết bị (bao gồm phiên hiện tại) sẽ bị đăng xuất ngay lập tức.
                  </p>
                </div>
              </div>
              <button
                type="button"
                disabled={revoking}
                onClick={() => setConfirmRevokeOpen(false)}
                className="p-1 rounded-lg text-ink-muted hover:bg-sidebar"
                aria-label="Đóng hộp thoại"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            {revokeError != null && (
              <ErrorBanner
                error={revokeError}
                title="Không thể thu hồi phiên đăng nhập"
              />
            )}

            <div className="flex justify-end gap-2.5 pt-2">
              <button
                type="button"
                disabled={revoking}
                onClick={() => setConfirmRevokeOpen(false)}
                className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={revoking}
                onClick={() => void handleConfirmRevokeSessions()}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 text-white text-sm font-medium hover:bg-rose-700 disabled:opacity-50 transition-colors"
              >
                {revoking && <Loader2 className="w-4 h-4 animate-spin" />}
                <span>Xác nhận đăng xuất tất cả</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
