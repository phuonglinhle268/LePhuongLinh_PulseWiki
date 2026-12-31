/**
 * Trang Quản lý Toàn bộ Thông báo (/notifications) (KAN-164).
 *
 * Hỗ trợ:
 * - Tìm kiếm theo nội dung thông báo.
 * - Lọc theo Trạng thái (Tất cả / Chưa đọc / Đã đọc), Loại thông báo, Sắp xếp (Mới nhất / Cũ nhất / Chưa đọc lên trước) và nút Xóa lọc.
 * - Nút "Đọc tất cả" ở góc phải.
 * - Xem chi tiết 1 thông báo qua Modal và điều hướng tới tài liệu / đề xuất liên quan.
 */

import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  CheckCheck,
  Clock,
  Eye,
  FileCheck2,
  Loader2,
  RotateCcw,
  Search,
  UserPlus,
  X,
} from "lucide-react";
import {
  listNotificationsApi,
  markAllNotificationsReadApi,
  markNotificationReadApi,
} from "../../api/notification.api";
import type { NotificationItem } from "../../types/notification.types";
import { formatDateTimeVn } from "../../utils/format";
import { EmptyState } from "../../components/common/EmptyState";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";

type ReadFilter = "ALL" | "UNREAD" | "READ";
type SortOrder = "NEWEST" | "OLDEST" | "UNREAD_FIRST";
type TypeFilter = "ALL" | "FLAG" | "CONFLICT" | "REVIEW" | "PROPOSAL";

function getNotificationTypeLabel(type: string): string {
  const upper = type.toUpperCase();
  if (upper.includes("JOIN_REQUEST")) return "Yêu cầu gia nhập";
  if (upper.includes("JOIN_APPROVED")) return "Phê duyệt gia nhập";
  if (upper.includes("ROLE_UPDATED")) return "Cập nhật quyền hạn";
  if (upper.includes("WELCOME")) return "Chào mừng thành viên";
  if (upper.includes("CONFLICT")) return "Xung đột nội dung";
  if (upper.includes("FLAG")) return "Báo cáo / Cần kiểm tra";
  if (upper.includes("REVIEW")) return "Nhắc rà soát";
  if (upper.includes("PROPOSAL")) return "Đề xuất chỉnh sửa";
  return type;
}

function resolveNotificationTarget(item: NotificationItem): string {
  const upper = item.type.toUpperCase();
  if (upper.includes("JOIN_REQUEST")) {
    return "/admin?tab=users&subtab=join_requests";
  }
  if (upper.includes("ROLE_UPDATED") || upper.includes("JOIN_APPROVED")) {
    return "/profile";
  }
  if (upper.includes("WELCOME")) {
    return "/";
  }
  if (upper.includes("PROPOSAL") || upper.includes("CONFLICT")) {
    return "/triage";
  }
  if (item.targetId) {
    return `/documents/${item.targetId}`;
  }
  return "/";
}

/** Trang hiển thị toàn bộ thông báo với bộ lọc, tìm kiếm và xem chi tiết. */
export function NotificationsPage() {
  const navigate = useNavigate();

  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [markingAll, setMarkingAll] = useState(false);

  const [searchQuery, setSearchQuery] = useState("");
  const [readFilter, setReadFilter] = useState<ReadFilter>("ALL");
  const [typeFilter, setTypeFilter] = useState<TypeFilter>("ALL");
  const [sortOrder, setSortOrder] = useState<SortOrder>("NEWEST");
  const [selectedItem, setSelectedItem] = useState<NotificationItem | null>(null);

  const fetchNotifications = useCallback(async (silent = false) => {
    if (!silent) {
      setLoading(true);
    }
    setLoadError(null);
    try {
      const items = await listNotificationsApi();
      setNotifications(items);
    } catch (err) {
      if (!silent) {
        setLoadError(err);
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    void fetchNotifications();
  }, [fetchNotifications]);

  // Tự động đồng bộ mỗi 15 giây khi trang đang mở
  useEffect(() => {
    const timer = window.setInterval(() => {
      if (document.visibilityState === "visible") {
        void fetchNotifications(true);
      }
    }, 15000);
    return () => window.clearInterval(timer);
  }, [fetchNotifications]);

  const unreadCount = notifications.filter((n) => !n.isRead).length;

  const hasActiveFilters =
    searchQuery.trim() !== "" ||
    readFilter !== "ALL" ||
    typeFilter !== "ALL" ||
    sortOrder !== "NEWEST";

  function clearFilters() {
    setSearchQuery("");
    setReadFilter("ALL");
    setTypeFilter("ALL");
    setSortOrder("NEWEST");
  }

  const filteredNotifications = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();

    const filtered = notifications.filter((item) => {
      if (readFilter === "UNREAD" && item.isRead) return false;
      if (readFilter === "READ" && !item.isRead) return false;

      if (typeFilter !== "ALL") {
        const upperType = item.type.toUpperCase();
        if (!upperType.includes(typeFilter)) return false;
      }

      if (q) {
        const typeLabel = getNotificationTypeLabel(item.type).toLowerCase();
        if (
          !item.title.toLowerCase().includes(q) &&
          !typeLabel.includes(q) &&
          !item.type.toLowerCase().includes(q)
        ) {
          return false;
        }
      }

      return true;
    });

    return [...filtered].sort((a, b) => {
      if (sortOrder === "UNREAD_FIRST" && a.isRead !== b.isRead) {
        return a.isRead ? 1 : -1;
      }
      const timeA = new Date(a.createdAt).getTime();
      const timeB = new Date(b.createdAt).getTime();
      return sortOrder === "OLDEST" ? timeA - timeB : timeB - timeA;
    });
  }, [notifications, searchQuery, readFilter, typeFilter, sortOrder]);

  async function markOneRead(item: NotificationItem) {
    if (item.isRead) return;
    setNotifications((prev) =>
      prev.map((n) => (n.id === item.id ? { ...n, isRead: true } : n))
    );
    setSelectedItem((prev) =>
      prev && prev.id === item.id ? { ...prev, isRead: true } : prev
    );
    try {
      await markNotificationReadApi(item.id);
    } catch {
      void fetchNotifications(true);
    }
  }

  async function handleMarkAllRead() {
    if (unreadCount === 0 || markingAll) return;
    setMarkingAll(true);
    setNotifications((prev) => prev.map((n) => ({ ...n, isRead: true })));
    try {
      await markAllNotificationsReadApi();
    } catch {
      void fetchNotifications(true);
    } finally {
      setMarkingAll(false);
    }
  }

  async function handleOpenTarget(item: NotificationItem) {
    await markOneRead(item);
    setSelectedItem(null);
    navigate(resolveNotificationTarget(item));
  }

  async function handleOpenDetail(item: NotificationItem) {
    setSelectedItem(item);
    await markOneRead(item);
  }

  function renderIcon(type: string) {
    const upper = type.toUpperCase();
    if (upper.includes("JOIN_REQUEST")) {
      return (
        <div className="w-9 h-9 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0">
          <UserPlus className="w-4 h-4" />
        </div>
      );
    }
    if (upper.includes("CONFLICT") || upper.includes("FLAG")) {
      return (
        <div className="w-9 h-9 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center shrink-0">
          <AlertTriangle className="w-4 h-4" />
        </div>
      );
    }
    if (upper.includes("REVIEW")) {
      return (
        <div className="w-9 h-9 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0">
          <Clock className="w-4 h-4" />
        </div>
      );
    }
    if (upper.includes("PROPOSAL")) {
      return (
        <div className="w-9 h-9 rounded-xl bg-ai-soft text-ai flex items-center justify-center shrink-0">
          <FileCheck2 className="w-4 h-4" />
        </div>
      );
    }
    return (
      <div className="w-9 h-9 rounded-xl bg-sidebar text-ink-muted flex items-center justify-center shrink-0">
        <Bell className="w-4 h-4" />
      </div>
    );
  }

  if (loading) {
    return <LoadingState message="Đang tải toàn bộ thông báo..." />;
  }

  if (loadError) {
    return (
      <div className="space-y-4">
        <ErrorBanner
          error={loadError}
          title="Không thể tải danh sách thông báo"
        />
        <button
          type="button"
          onClick={() => void fetchNotifications()}
          className="px-4 py-2 rounded-xl bg-brand text-white text-sm font-medium hover:bg-brand-hover"
        >
          Thử lại
        </button>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {/* Đầu trang */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-2xl font-bold text-ink tracking-tight">
              Tất cả thông báo
            </h1>
            {unreadCount > 0 ? (
              <StatusBadge variant="brand">{unreadCount} chưa đọc</StatusBadge>
            ) : (
              <StatusBadge variant="neutral">Đã đọc hết</StatusBadge>
            )}
          </div>
          <p className="text-xs text-ink-muted mt-1">
            Theo dõi cảnh báo tài liệu, xung đột nội dung, nhắc lịch rà soát và đề xuất chỉnh sửa.
          </p>
        </div>

        <button
          type="button"
          disabled={unreadCount === 0 || markingAll}
          onClick={() => void handleMarkAllRead()}
          className="inline-flex items-center gap-2 px-4 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm font-semibold text-brand hover:bg-brand-soft/50 disabled:opacity-45 disabled:cursor-not-allowed transition-colors self-start sm:self-auto"
        >
          {markingAll ? (
            <Loader2 className="w-4 h-4 animate-spin" />
          ) : (
            <CheckCheck className="w-4 h-4" />
          )}
          <span>Đọc tất cả</span>
        </button>
      </div>

      {/* Thanh tìm kiếm & Bộ lọc */}
      <div className="rounded-2xl bg-canvas border border-line p-4 shadow-sm space-y-3">
        <div className="grid grid-cols-1 md:grid-cols-12 gap-3">
          <div className="md:col-span-5 relative">
            <Search className="w-4 h-4 text-ink-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm kiếm theo nội dung hoặc loại thông báo..."
              className="w-full pl-9 pr-3 py-2 rounded-xl border border-line bg-canvas text-sm text-ink placeholder:text-ink-muted/70 focus:outline-none focus:border-brand focus:ring-2 focus:ring-brand/20"
            />
          </div>

          <div className="md:col-span-2">
            <select
              aria-label="Lọc theo trạng thái đọc"
              value={readFilter}
              onChange={(e) => setReadFilter(e.target.value as ReadFilter)}
              className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink focus:outline-none focus:border-brand"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="UNREAD">Chưa đọc</option>
              <option value="READ">Đã đọc</option>
            </select>
          </div>

          <div className="md:col-span-3">
            <select
              aria-label="Lọc theo loại thông báo"
              value={typeFilter}
              onChange={(e) => setTypeFilter(e.target.value as TypeFilter)}
              className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink focus:outline-none focus:border-brand"
            >
              <option value="ALL">Tất cả loại thông báo</option>
              <option value="FLAG">Báo cáo / Cần kiểm tra</option>
              <option value="CONFLICT">Xung đột nội dung</option>
              <option value="REVIEW">Nhắc rà soát</option>
              <option value="PROPOSAL">Đề xuất chỉnh sửa</option>
            </select>
          </div>

          <div className="md:col-span-2">
            <select
              aria-label="Sắp xếp thông báo"
              value={sortOrder}
              onChange={(e) => setSortOrder(e.target.value as SortOrder)}
              className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink focus:outline-none focus:border-brand"
            >
              <option value="NEWEST">Mới nhất</option>
              <option value="OLDEST">Cũ nhất</option>
              <option value="UNREAD_FIRST">Chưa đọc trước</option>
            </select>
          </div>
        </div>

        <div className="flex items-center justify-between text-xs text-ink-muted">
          <span>
            Hiển thị <strong className="text-ink">{filteredNotifications.length}</strong> /{" "}
            {notifications.length} thông báo
          </span>
          {hasActiveFilters && (
            <button
              type="button"
              onClick={clearFilters}
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-brand hover:underline"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Xóa lọc</span>
            </button>
          )}
        </div>
      </div>

      {/* Danh sách thông báo */}
      {filteredNotifications.length === 0 ? (
        <EmptyState
          title="Không có thông báo phù hợp"
          description={
            hasActiveFilters
              ? "Thử thay đổi từ khóa tìm kiếm hoặc bấm Xóa lọc để xem toàn bộ thông báo."
              : "Hiện tại bạn chưa có thông báo nào từ hệ thống."
          }
        />
      ) : (
        <div className="rounded-2xl bg-canvas border border-line divide-y divide-line overflow-hidden shadow-sm">
          {filteredNotifications.map((item) => (
            <div
              key={item.id}
              className={`p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-4 transition-colors ${
                !item.isRead ? "bg-brand-soft/20" : "bg-canvas hover:bg-sidebar/40"
              }`}
            >
              <div className="flex items-start gap-3.5 min-w-0">
                {renderIcon(item.type)}
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge variant={!item.isRead ? "brand" : "neutral"}>
                      {getNotificationTypeLabel(item.type)}
                    </StatusBadge>
                    {!item.isRead && (
                      <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-brand">
                        <span className="w-1.5 h-1.5 rounded-full bg-brand" />
                        Chưa đọc
                      </span>
                    )}
                  </div>
                  <p
                    className={`text-sm leading-snug ${
                      !item.isRead ? "font-semibold text-ink" : "font-medium text-ink-muted"
                    }`}
                  >
                    {item.title}
                  </p>
                  <div className="text-xs text-ink-muted">
                    {formatDateTimeVn(item.createdAt)}
                  </div>
                </div>
              </div>

              <div className="flex items-center gap-2 shrink-0 self-end sm:self-center">
                <button
                  type="button"
                  onClick={() => void handleOpenDetail(item)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line bg-canvas text-xs font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  <Eye className="w-3.5 h-3.5 text-ink-muted" />
                  <span>Chi tiết</span>
                </button>
                <button
                  type="button"
                  onClick={() => void handleOpenTarget(item)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-brand text-white text-xs font-semibold hover:bg-brand-hover transition-colors"
                >
                  <span>Mở mục liên quan</span>
                  <ArrowRight className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Modal xem chi tiết 1 thông báo */}
      {selectedItem && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setSelectedItem(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="notif-detail-title"
            className="animate-pop-in w-full max-w-lg rounded-2xl bg-canvas border border-line shadow-2xl p-6 space-y-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-3">
                {renderIcon(selectedItem.type)}
                <div>
                  <h2 id="notif-detail-title" className="text-base font-bold text-ink">
                    Chi tiết thông báo
                  </h2>
                  <p className="text-xs text-ink-muted">
                    {getNotificationTypeLabel(selectedItem.type)}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setSelectedItem(null)}
                aria-label="Đóng chi tiết thông báo"
                className="p-1 rounded-lg text-ink-muted hover:bg-sidebar"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="rounded-xl bg-sidebar/60 border border-line p-4 space-y-3 text-sm">
              <div>
                <div className="text-[11px] font-medium text-ink-muted">Nội dung</div>
                <div className="font-semibold text-ink mt-0.5 leading-relaxed">
                  {selectedItem.title}
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3 text-xs pt-2 border-t border-line/70">
                <div>
                  <div className="text-ink-muted">Thời gian</div>
                  <div className="font-medium text-ink mt-0.5">
                    {formatDateTimeVn(selectedItem.createdAt)}
                  </div>
                </div>
                <div>
                  <div className="text-ink-muted">Trạng thái</div>
                  <div className="mt-0.5">
                    <StatusBadge variant={selectedItem.isRead ? "neutral" : "brand"}>
                      {selectedItem.isRead ? "Đã đọc" : "Chưa đọc"}
                    </StatusBadge>
                  </div>
                </div>
              </div>
            </div>

            <div className="flex justify-end gap-2.5">
              <button
                type="button"
                onClick={() => setSelectedItem(null)}
                className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar"
              >
                Đóng
              </button>
              <button
                type="button"
                onClick={() => void handleOpenTarget(selectedItem)}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-brand text-white text-sm font-semibold hover:bg-brand-hover"
              >
                <span>Đi tới mục liên quan</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
