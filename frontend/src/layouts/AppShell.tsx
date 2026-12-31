/**
 * Khung giao diện chính AppShell của PulseWiki AI.
 *
 * Gồm 3 vùng chuẩn Fresh Warm Editorial:
 * - Header (56px): thương hiệu + tên công ty, ô Tìm nhanh (Ctrl+K), popover Thông báo & Hồ sơ
 *   (có nút X đóng trực tiếp + bấm ra ngoài màn hình hoặc nhấn Esc tự động thoát ngay).
 * - Sidebar trái (256px, hỗ trợ drawer trên mobile): Điều hướng chức năng + Cây phòng ban cố định.
 * - Vùng nội dung chính (Main canvas): Nền trắng thoáng #FFFFFF.
 */

import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import {
  Activity,
  AlertTriangle,
  Bell,
  BookOpen,
  Building2,
  CheckCheck,
  ChevronDown,
  Clock,
  FileCheck2,
  FolderKanban,
  Home,
  KeyRound,
  Loader2,
  LogOut,
  Menu,
  MessageSquareText,
  Search,
  Settings,
  ShieldCheck,
  Upload,
  UserCircle2,
  UserPlus,
  X,
} from "lucide-react";
import { useAuth } from "../hooks/useAuth";
import {
  listNotificationsApi,
  markAllNotificationsReadApi,
  markNotificationReadApi,
} from "../api/notification.api";
import type { NotificationItem } from "../types/notification.types";
import { formatDateTimeVn, getInitials, ROLE_LABELS } from "../utils/format";
import { StatusBadge } from "../components/common/StatusBadge";
import { QuickSearchModal } from "../components/common/QuickSearchModal";
import { PulseWikiLogo } from "../components/auth/PulseWikiLogo";
import { ChangePasswordModal } from "../pages/auth/ChangePasswordModal";

interface AppShellProps {
  children: ReactNode;
}

/** Khung ứng dụng đã xác thực bọc các trang Workspace & Quản trị Công ty. */
export function AppShell({ children }: AppShellProps) {
  const { user, orgSettings, departments, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();

  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [quickSearchOpen, setQuickSearchOpen] = useState(false);
  const [notifOpen, setNotifOpen] = useState(false);
  const [profileMenuOpen, setProfileMenuOpen] = useState(false);
  const [changePwdOpen, setChangePwdOpen] = useState(false);

  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [notifLoading, setNotifLoading] = useState(false);
  const [notifError, setNotifError] = useState(false);
  const [markingAllRead, setMarkingAllRead] = useState(false);

  // Tham chiếu 2 cụm popover để bắt sự kiện click ra ngoài màn hình chắc chắn 100%
  const notifContainerRef = useRef<HTMLDivElement>(null);
  const profileContainerRef = useRef<HTMLDivElement>(null);

  const canUseOrgNotifications = Boolean(
    user && user.role !== "SYSTEM_ADMIN" && user.orgId
  );

  const loadNotifications = useCallback(async (silent = false) => {
    if (!canUseOrgNotifications) {
      setNotifications([]);
      return;
    }
    if (!silent) {
      setNotifLoading(true);
    }
    setNotifError(false);
    try {
      const items = await listNotificationsApi();
      setNotifications(items);
    } catch {
      if (!silent) {
        setNotifError(true);
      }
    } finally {
      if (!silent) {
        setNotifLoading(false);
      }
    }
  }, [canUseOrgNotifications]);

  useEffect(() => {
    void loadNotifications();
  }, [loadNotifications]);

  // Tự động làm mới thông báo định kỳ mỗi 15 giây & khi người dùng quay lại tab (realtime polling)
  useEffect(() => {
    if (!canUseOrgNotifications) return;

    const timer = window.setInterval(() => {
      if (document.visibilityState === "visible") {
        void loadNotifications(true);
      }
    }, 15000);

    const handleVisibility = () => {
      if (document.visibilityState === "visible") {
        void loadNotifications(true);
      }
    };
    document.addEventListener("visibilitychange", handleVisibility);

    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", handleVisibility);
    };
  }, [canUseOrgNotifications, loadNotifications]);

  // Phím tắt toàn cục Ctrl+K / Cmd+K mở modal tìm nhanh
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setQuickSearchOpen((prev) => !prev);
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  // Tự động đóng popover Thông báo / Hồ sơ khi nhấn ra ngoài màn hình hoặc bấm phím Esc
  useEffect(() => {
    if (!notifOpen && !profileMenuOpen) {
      return;
    }

    const handlePointerDown = (event: MouseEvent) => {
      const target = event.target as Node;
      if (
        notifOpen &&
        notifContainerRef.current &&
        !notifContainerRef.current.contains(target)
      ) {
        setNotifOpen(false);
      }
      if (
        profileMenuOpen &&
        profileContainerRef.current &&
        !profileContainerRef.current.contains(target)
      ) {
        setProfileMenuOpen(false);
      }
    };

    const handleEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setNotifOpen(false);
        setProfileMenuOpen(false);
      }
    };

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("keydown", handleEscape);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("keydown", handleEscape);
    };
  }, [notifOpen, profileMenuOpen]);

  if (!user) {
    return null;
  }

  const canAccessAdmin = user.role === "COMPANY_ADMIN" || user.role === "DOC_OWNER";
  const canUploadSmartIdp = user.role !== "VIEWER";
  const isHomeActive = location.pathname === "/";
  const isDocumentsActive = location.pathname.startsWith("/documents");
  const isIdpActive = location.pathname.startsWith("/idp");
  const isRagActive = location.pathname.startsWith("/rag");
  const isTriageActive = location.pathname.startsWith("/triage");
  const isHealthActive = location.pathname.startsWith("/health");
  const isAdminActive = location.pathname.startsWith("/admin");

  const unreadCount = notifications.filter((item) => !item.isRead).length;

  function resolveNotificationTarget(item: NotificationItem): string {
    const upperType = item.type.toUpperCase();
    if (upperType.includes("JOIN_REQUEST")) {
      return "/admin?tab=users&subtab=join_requests";
    }
    if (upperType.includes("ROLE_UPDATED") || upperType.includes("JOIN_APPROVED")) {
      return "/profile";
    }
    if (upperType.includes("WELCOME")) {
      return "/";
    }
    if (upperType.includes("PROPOSAL") || upperType.includes("CONFLICT")) {
      return "/triage";
    }
    if (item.targetId) {
      return `/documents/${item.targetId}`;
    }
    return "/";
  }

  function renderNotificationIcon(type: string) {
    const upperType = type.toUpperCase();
    if (upperType.includes("JOIN_REQUEST")) {
      return (
        <div className="w-7 h-7 rounded-lg bg-brand-soft text-brand flex items-center justify-center shrink-0">
          <UserPlus className="w-3.5 h-3.5" />
        </div>
      );
    }
    if (upperType.includes("CONFLICT") || upperType.includes("FLAG")) {
      return (
        <div className="w-7 h-7 rounded-lg bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
          <AlertTriangle className="w-3.5 h-3.5" />
        </div>
      );
    }
    if (upperType.includes("REVIEW")) {
      return (
        <div className="w-7 h-7 rounded-lg bg-brand-soft text-brand flex items-center justify-center shrink-0">
          <Clock className="w-3.5 h-3.5" />
        </div>
      );
    }
    if (upperType.includes("PROPOSAL")) {
      return (
        <div className="w-7 h-7 rounded-lg bg-ai-soft text-ai flex items-center justify-center shrink-0">
          <FileCheck2 className="w-3.5 h-3.5" />
        </div>
      );
    }
    return (
      <div className="w-7 h-7 rounded-lg bg-sidebar text-ink-muted flex items-center justify-center shrink-0">
        <Bell className="w-3.5 h-3.5" />
      </div>
    );
  }

  async function handleNotificationClick(item: NotificationItem) {
    if (!item.isRead) {
      setNotifications((prev) =>
        prev.map((n) => (n.id === item.id ? { ...n, isRead: true } : n))
      );
      try {
        await markNotificationReadApi(item.id);
      } catch {
        // Không chặn điều hướng nếu đánh dấu đã đọc thất bại tạm thời
      }
    }
    setNotifOpen(false);
    navigate(resolveNotificationTarget(item));
  }

  async function handleMarkAllRead() {
    if (unreadCount === 0 || markingAllRead) return;
    setMarkingAllRead(true);
    setNotifications((prev) => prev.map((n) => ({ ...n, isRead: true })));
    try {
      await markAllNotificationsReadApi();
    } catch {
      void loadNotifications(true);
    } finally {
      setMarkingAllRead(false);
    }
  }

  function handleLogout(notice?: string) {
    setProfileMenuOpen(false);
    logout(notice);
    navigate("/login", { replace: true });
  }

  const sidebarContent = (
    <div className="flex flex-col h-full">
      {/* Thẻ tóm tắt Không gian làm việc hiện tại — tối giản, nhẹ nhàng hơn */}
      <div className="px-3 py-2.5 mb-3 rounded-xl bg-white/80 border border-line/80 shadow-[0_2px_10px_-4px_rgba(28,25,23,0.06)]">
        <div className="flex items-center gap-2">
          <div className="w-6 h-6 rounded-lg bg-brand-soft text-brand flex items-center justify-center shrink-0">
            <Building2 className="w-3.5 h-3.5" />
          </div>
          <span className="text-sm font-semibold text-ink truncate">
            {orgSettings?.orgName ?? "Không gian nền tảng"}
          </span>
        </div>
        {orgSettings && (
          <div className="mt-2 flex items-center justify-between text-[11px] text-ink-muted">
            <span className="font-mono truncate">{orgSettings.slug}</span>
            <span
              title="Mã tham gia nội bộ của công ty"
              className="px-1.5 py-0.5 rounded-md bg-sidebar border border-line/80 text-ink font-mono font-medium"
            >
              {orgSettings.joinCode}
            </span>
          </div>
        )}
      </div>

      {/* Điều hướng chức năng chính */}
      <nav className="space-y-1 text-sm" aria-label="Điều hướng chính">
        <div className="px-3 pt-2 pb-1 text-[11px] font-semibold uppercase tracking-wider text-ink-muted">
          Không gian làm việc
        </div>

        <Link
          to="/"
          onClick={() => setMobileMenuOpen(false)}
          className={`flex items-center gap-2.5 px-3 py-2 rounded-xl transition-all duration-150 ${
            isHomeActive
              ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
              : "text-ink-muted hover:bg-canvas hover:text-ink"
          }`}
        >
          <Home className="w-4 h-4 shrink-0" />
          <span>Tổng quan Workspace</span>
        </Link>

        <Link
          to="/documents"
          onClick={() => setMobileMenuOpen(false)}
          className={`flex items-center gap-2.5 px-3 py-2 rounded-xl transition-all duration-150 ${
            isDocumentsActive
              ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
              : "text-ink-muted hover:bg-canvas hover:text-ink"
          }`}
        >
          <BookOpen className="w-4 h-4 shrink-0" />
          <span>Kho Wiki nội bộ</span>
        </Link>

        {canUploadSmartIdp && (
          <Link
            to="/idp/upload"
            onClick={() => setMobileMenuOpen(false)}
            className={`flex items-center gap-2.5 px-3 py-2 rounded-xl transition-all duration-150 ${
              isIdpActive
                ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
                : "text-ink-muted hover:bg-canvas hover:text-ink"
            }`}
          >
            <Upload className="w-4 h-4 shrink-0" />
            <span>Tải lên tài liệu thông minh</span>
          </Link>
        )}

        <Link
          to="/rag"
          onClick={() => setMobileMenuOpen(false)}
          className={`flex items-center justify-between px-3 py-2 rounded-xl transition-all duration-150 ${
            isRagActive
              ? "bg-ai-soft text-ai font-semibold shadow-sm shadow-ai/5"
              : "text-ink-muted hover:bg-canvas hover:text-ink"
          }`}
        >
          <span className="flex items-center gap-2.5">
            <MessageSquareText className="w-4 h-4 shrink-0 text-ai" />
            <span>Hỏi đáp AI</span>
          </span>
        </Link>

        {canUploadSmartIdp && (
          <Link
            to="/triage"
            onClick={() => setMobileMenuOpen(false)}
            className={`flex items-center gap-2.5 px-3 py-2 rounded-xl transition-all duration-150 ${
              isTriageActive
                ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
                : "text-ink-muted hover:bg-canvas hover:text-ink"
            }`}
          >
            <ShieldCheck className="w-4 h-4 shrink-0" />
            <span>Duyệt đề xuất &amp; Triage</span>
          </Link>
        )}

        {canAccessAdmin && (
          <Link
            to="/health"
            onClick={() => setMobileMenuOpen(false)}
            className={`flex items-center gap-2.5 px-3 py-2 rounded-xl transition-all duration-150 ${
              isHealthActive
                ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
                : "text-ink-muted hover:bg-canvas hover:text-ink"
            }`}
          >
            <Activity className="w-4 h-4 shrink-0" />
            <span>Sức khỏe tri thức</span>
          </Link>
        )}
      </nav>

      {/* Cây Phòng ban cố định */}
      <div className="mt-5 flex-1 min-h-0 flex flex-col">
        <div className="px-3 pb-1.5 flex items-center justify-between">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted">
            Phòng ban ({departments.length})
          </span>
          {user.role === "COMPANY_ADMIN" && (
            <Link
              to="/admin?tab=departments"
              onClick={() => setMobileMenuOpen(false)}
              className="text-[11px] text-brand hover:underline font-medium"
            >
              Quản lý
            </Link>
          )}
        </div>

        <div className="space-y-0.5 overflow-y-auto pr-1">
          {departments.length === 0 ? (
            <div className="px-3 py-2 text-xs text-ink-muted">Chưa có phòng ban nào.</div>
          ) : (
            departments.map((dept) => {
              const isMember = user.departmentIds.includes(dept.id);
              return (
                <Link
                  key={dept.id}
                  to={user.role === "COMPANY_ADMIN" ? "/admin?tab=departments" : "/"}
                  onClick={() => setMobileMenuOpen(false)}
                  className="flex items-center justify-between gap-2 px-3 py-1.5 rounded-lg text-sm text-ink-muted hover:bg-canvas hover:text-ink transition-colors"
                >
                  <span className="flex items-center gap-2 min-w-0">
                    <FolderKanban className="w-3.5 h-3.5 text-brand/80 shrink-0" />
                    <span className="truncate">{dept.name}</span>
                  </span>
                  {isMember && (
                    <span
                      title="Bạn là thành viên phòng ban này"
                      className="w-2 h-2 rounded-full bg-ai ring-2 ring-ai-soft shrink-0"
                    />
                  )}
                </Link>
              );
            })
          )}
        </div>
      </div>

      {/* Lối vào Quản trị Công ty */}
      {canAccessAdmin && (
        <div className="pt-3 mt-3 border-t border-line">
          <Link
            to="/admin"
            onClick={() => setMobileMenuOpen(false)}
            className={`flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-sm transition-all duration-150 ${
              isAdminActive
                ? "bg-brand-soft text-brand font-semibold shadow-sm shadow-brand/5"
                : "text-ink-muted hover:bg-canvas hover:text-ink"
            }`}
          >
            {user.role === "COMPANY_ADMIN" ? (
              <Settings className="w-4 h-4 shrink-0" />
            ) : (
              <ShieldCheck className="w-4 h-4 shrink-0" />
            )}
            <span>
              {user.role === "COMPANY_ADMIN"
                ? "Quản trị công ty"
                : "Bảo mật & Nhật ký"}
            </span>
          </Link>
        </div>
      )}
    </div>
  );

  return (
    <div className="min-h-screen flex flex-col bg-workspace-atmosphere text-ink">
      {/* Dải nhấn chuyển sắc thương hiệu cực mảnh ở mép trên cùng toàn ứng dụng */}
      <div
        aria-hidden="true"
        className="h-[2.5px] w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai shrink-0 sticky top-0 z-50"
      />

      {/* Thanh Header cố định trên cùng */}
      <header className="h-14 border-b border-line/80 px-4 lg:px-6 flex items-center justify-between gap-3 bg-white/85 backdrop-blur-md sticky top-[2.5px] z-40">
        {/* Trái: Nút menu mobile + Biểu trưng thương hiệu thống nhất */}
        <div className="flex items-center gap-2.5 min-w-0">
          <button
            type="button"
            onClick={() => setMobileMenuOpen(true)}
            className="md:hidden p-1.5 rounded-lg text-ink-muted hover:bg-sidebar"
            aria-label="Mở menu điều hướng"
          >
            <Menu className="w-5 h-5" />
          </button>

          <Link to="/" className="shrink-0 hover:opacity-95 transition-opacity">
            <PulseWikiLogo size="sm" showTagline={false} />
          </Link>

          {orgSettings && (
            <span className="hidden lg:inline-flex items-center text-xs text-ink-muted border-l border-line pl-3 truncate max-w-[200px]">
              {orgSettings.orgName}
            </span>
          )}
        </div>

        {/* Giữa: Thanh tìm nhanh kích hoạt Ctrl+K */}
        <button
          type="button"
          onClick={() => setQuickSearchOpen(true)}
          className="hidden sm:flex items-center justify-between gap-2 px-3.5 py-1.5 rounded-xl bg-sidebar border border-line hover:border-brand/40 hover:bg-canvas text-sm text-ink-muted w-full max-w-sm transition-all duration-150"
        >
          <span className="flex items-center gap-2 truncate">
            <Search className="w-4 h-4 shrink-0" />
            <span className="truncate">Tìm phòng ban, cài đặt, nhật ký...</span>
          </span>
          <kbd className="text-[11px] font-mono px-1.5 py-0.5 rounded-md bg-canvas border border-line text-ink-muted shrink-0">
            Ctrl K
          </kbd>
        </button>

        {/* Phải: Thông báo + Hồ sơ người dùng */}
        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            onClick={() => setQuickSearchOpen(true)}
            className="sm:hidden p-2 rounded-lg text-ink-muted hover:bg-sidebar"
            aria-label="Tìm nhanh"
          >
            <Search className="w-4 h-4" />
          </button>

          {/* Popover Thông báo (nối thật /api/v1/notifications) */}
          <div ref={notifContainerRef} className="relative">
            <button
              type="button"
              onClick={() => {
                const nextOpen = !notifOpen;
                setNotifOpen(nextOpen);
                setProfileMenuOpen(false);
                if (nextOpen) {
                  void loadNotifications();
                }
              }}
              aria-expanded={notifOpen}
              aria-haspopup="dialog"
              aria-label="Mở thông báo"
              className={`p-2 rounded-xl transition-colors relative ${
                notifOpen
                  ? "bg-brand-soft text-brand"
                  : "text-ink-muted hover:bg-sidebar hover:text-ink"
              }`}
            >
              <Bell className="w-4 h-4" />
              {unreadCount > 0 && (
                <span className="min-w-[18px] h-[18px] px-1 rounded-full bg-brand text-white text-[10px] font-bold flex items-center justify-center ring-2 ring-canvas absolute -top-0.5 -right-0.5">
                  {unreadCount > 99 ? "99+" : unreadCount}
                </span>
              )}
            </button>

            {notifOpen && (
              <div
                role="dialog"
                aria-label="Thông báo hệ thống"
                className="animate-pop-in absolute right-0 mt-2 w-80 sm:w-96 rounded-2xl bg-canvas border border-line shadow-xl shadow-ink/10 z-50 overflow-hidden"
              >
                <div className="px-4 py-3 border-b border-line flex items-center justify-between gap-2 bg-sidebar/50">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-semibold text-ink">Thông báo</span>
                    {unreadCount > 0 ? (
                      <StatusBadge variant="brand">{unreadCount} chưa đọc</StatusBadge>
                    ) : (
                      <StatusBadge variant="neutral">Đã đọc hết</StatusBadge>
                    )}
                  </div>
                  <div className="flex items-center gap-1.5">
                    {canUseOrgNotifications && (
                      <button
                        type="button"
                        disabled={unreadCount === 0 || markingAllRead}
                        onClick={() => void handleMarkAllRead()}
                        className="inline-flex items-center gap-1 px-2 py-1 rounded-lg text-[11px] font-semibold text-brand hover:bg-brand-soft/60 disabled:opacity-40 disabled:cursor-not-allowed transition-colors"
                      >
                        <CheckCheck className="w-3.5 h-3.5" />
                        <span>Đọc tất cả</span>
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => setNotifOpen(false)}
                      aria-label="Đóng bảng thông báo"
                      className="p-1 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
                    >
                      <X className="w-4 h-4" />
                    </button>
                  </div>
                </div>

                <div className="max-h-96 overflow-y-auto divide-y divide-line/70">
                  {!canUseOrgNotifications ? (
                    <div className="p-5 text-center text-xs text-ink-muted">
                      Tài khoản quản trị nền tảng không nhận thông báo tài liệu công ty.
                    </div>
                  ) : notifLoading && notifications.length === 0 ? (
                    <div className="p-6 flex items-center justify-center gap-2 text-xs text-ink-muted">
                      <Loader2 className="w-4 h-4 animate-spin text-brand" />
                      <span>Đang tải thông báo...</span>
                    </div>
                  ) : notifError ? (
                    <div className="p-5 text-center space-y-2">
                      <p className="text-xs text-rose-600">Không thể tải danh sách thông báo.</p>
                      <button
                        type="button"
                        onClick={() => void loadNotifications()}
                        className="px-3 py-1 rounded-lg border border-line text-xs font-medium text-ink hover:bg-sidebar"
                      >
                        Thử lại
                      </button>
                    </div>
                  ) : notifications.length === 0 ? (
                    <div className="p-6 text-center text-xs text-ink-muted">
                      Hiện chưa có thông báo nào. Cảnh báo rà soát tài liệu, xung đột hoặc đề xuất mới sẽ hiển thị tại đây.
                    </div>
                  ) : (
                    notifications.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => void handleNotificationClick(item)}
                        className={`w-full px-4 py-3 text-left flex items-start gap-3 transition-colors hover:bg-sidebar/70 ${
                          !item.isRead ? "bg-brand-soft/25" : "bg-canvas"
                        }`}
                      >
                        {renderNotificationIcon(item.type)}
                        <div className="min-w-0 flex-1 space-y-1">
                          <div className="flex items-start justify-between gap-2">
                            <span
                              className={`text-xs leading-snug ${
                                !item.isRead ? "font-semibold text-ink" : "font-medium text-ink-muted"
                              }`}
                            >
                              {item.title}
                            </span>
                            {!item.isRead && (
                              <span
                                title="Chưa đọc"
                                className="w-2 h-2 rounded-full bg-brand shrink-0 mt-1"
                              />
                            )}
                          </div>
                          <div className="text-[11px] text-ink-muted">
                            {formatDateTimeVn(item.createdAt)}
                          </div>
                        </div>
                      </button>
                    ))
                  )}
                </div>

                {canUseOrgNotifications && (
                  <div className="px-4 py-2.5 border-t border-line bg-sidebar/40">
                    <Link
                      to="/notifications"
                      onClick={() => setNotifOpen(false)}
                      className="block w-full text-center text-xs font-semibold text-brand hover:text-brand-hover hover:underline py-1"
                    >
                      Xem tất cả thông báo →
                    </Link>
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Menu Hồ sơ người dùng (có nút X + click ngoài màn hình / Esc để đóng) */}
          <div ref={profileContainerRef} className="relative">
            <button
              type="button"
              onClick={() => {
                setProfileMenuOpen((prev) => !prev);
                setNotifOpen(false);
              }}
              aria-expanded={profileMenuOpen}
              aria-haspopup="menu"
              className={`flex items-center gap-2 pl-1.5 pr-2.5 py-1 rounded-xl border transition-all duration-150 ${
                profileMenuOpen
                  ? "border-brand/40 bg-brand-soft/40 shadow-sm"
                  : "border-line hover:bg-sidebar"
              }`}
            >
              {user.avatarUrl ? (
                <img
                  src={user.avatarUrl}
                  alt={user.fullName}
                  className="w-7 h-7 rounded-lg object-cover border border-line/60"
                />
              ) : (
                <div className="w-7 h-7 rounded-lg bg-brand-soft text-brand text-xs font-bold flex items-center justify-center">
                  {getInitials(user.fullName)}
                </div>
              )}
              <div className="hidden md:block text-left leading-tight">
                <div className="text-xs font-semibold text-ink max-w-[140px] truncate">
                  {user.fullName}
                </div>
                <div className="text-[11px] text-ink-muted">{ROLE_LABELS[user.role]}</div>
              </div>
              <ChevronDown
                className={`w-3.5 h-3.5 text-ink-muted hidden md:block transition-transform duration-150 ${
                  profileMenuOpen ? "rotate-180" : ""
                }`}
              />
            </button>

            {profileMenuOpen && (
              <div
                role="menu"
                aria-label="Thông tin tài khoản"
                className="animate-pop-in absolute right-0 mt-2 w-72 rounded-2xl bg-canvas border border-line shadow-xl shadow-ink/10 z-50 overflow-hidden"
              >
                <div className="px-4 py-3.5 border-b border-line bg-sidebar/60 flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <div className="text-sm font-semibold text-ink truncate">
                      {user.fullName}
                    </div>
                    <div className="text-xs text-ink-muted truncate mt-0.5">{user.email}</div>
                    <div className="mt-2.5">
                      <StatusBadge variant="brand">{ROLE_LABELS[user.role]}</StatusBadge>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => setProfileMenuOpen(false)}
                    aria-label="Đóng menu tài khoản"
                    className="p-1 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors shrink-0"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </div>

                <div className="p-1.5 space-y-0.5 text-sm">
                  <Link
                    to="/profile"
                    role="menuitem"
                    onClick={() => setProfileMenuOpen(false)}
                    className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-ink hover:bg-sidebar text-left transition-colors"
                  >
                    <UserCircle2 className="w-4 h-4 text-ink-muted" />
                    <span>Hồ sơ cá nhân</span>
                  </Link>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      setProfileMenuOpen(false);
                      setChangePwdOpen(true);
                    }}
                    className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-ink hover:bg-sidebar text-left transition-colors"
                  >
                    <KeyRound className="w-4 h-4 text-ink-muted" />
                    <span>Đổi mật khẩu</span>
                  </button>

                  <button
                    type="button"
                    role="menuitem"
                    onClick={() => handleLogout()}
                    className="w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-rose-700 hover:bg-rose-50 text-left transition-colors"
                  >
                    <LogOut className="w-4 h-4" />
                    <span>Đăng xuất</span>
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      </header>

      {/* Thân trang: Sidebar trái + Nội dung chính */}
      <div className="flex flex-1 min-h-0">
        {/* Sidebar Desktop */}
        <aside className="w-64 border-r border-line/80 bg-[#FAF8F5]/85 backdrop-blur-sm p-3.5 hidden md:flex flex-col shrink-0 sticky top-[58.5px] h-[calc(100vh-58.5px)]">
          {sidebarContent}
        </aside>

        {/* Sidebar Drawer Mobile */}
        {mobileMenuOpen && (
          <div
            className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[1px] md:hidden flex"
            onClick={() => setMobileMenuOpen(false)}
          >
            <aside
              className="w-72 max-w-[85vw] bg-sidebar h-full p-4 flex flex-col shadow-2xl"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="flex items-center justify-between pb-3 mb-2 border-b border-line">
                <span className="font-semibold text-ink">Điều hướng</span>
                <button
                  type="button"
                  onClick={() => setMobileMenuOpen(false)}
                  className="p-1 rounded-lg text-ink-muted hover:bg-surface-container"
                  aria-label="Đóng menu"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <div className="flex-1 min-h-0">{sidebarContent}</div>
            </aside>
          </div>
        )}

        {/* Vùng nội dung chính với khoảng thở rộng và chiều sâu nền Editorial */}
        <main className="flex-1 min-w-0">
          <div className="max-w-6xl mx-auto px-5 sm:px-8 lg:px-10 py-7 sm:py-9">
            {children}
          </div>
        </main>
      </div>

      {/* Modal Tìm nhanh toàn cục (Ctrl+K) */}
      <QuickSearchModal
        open={quickSearchOpen}
        onClose={() => setQuickSearchOpen(false)}
        departments={departments}
        userRole={user.role}
      />

      {/* Modal Đổi mật khẩu */}
      <ChangePasswordModal
        open={changePwdOpen}
        onClose={() => setChangePwdOpen(false)}
        onSuccessLogout={(notice) => handleLogout(notice)}
      />
    </div>
  );
}
