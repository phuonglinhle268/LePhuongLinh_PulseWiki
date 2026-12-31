/**
 * Tab Tra cứu Nhật ký Kiểm toán bất biến dành cho Quản trị Công ty và Chủ tài liệu.
 *
 * - Chỉ hiển thị ở chế độ đọc (không cho phép chỉnh sửa hoặc xóa bản ghi).
 * - Hỗ trợ lọc theo hành động, loại đối tượng, khoảng ngày và phân trang.
 * - Chi tiết metadata luôn được lọc sạch dữ liệu nhạy cảm.
 */

import { useCallback, useEffect, useState } from "react";
import {
  ChevronLeft,
  ChevronRight,
  Download,
  Eye,
  Filter,
  Loader2,
  Lock,
  RefreshCw,
  RotateCcw,
} from "lucide-react";
import { exportAuditLogsCsvApi, listAuditLogsApi } from "../../api/audit.api";
import { useAuth } from "../../hooks/useAuth";
import type { AuditLogItem } from "../../types/audit.types";
import type { PagedResponse } from "../../types/common.types";
import {
  AUDIT_ACTION_LABELS,
  formatAuditAction,
  formatDateTimeVn,
} from "../../utils/format";
import { StatusBadge } from "../../components/common/StatusBadge";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { EmptyState } from "../../components/common/EmptyState";

const ACTION_OPTIONS = Object.keys(AUDIT_ACTION_LABELS);

/** Ánh xạ tên loại đối tượng thân thiện với người dùng cuối. */
const TARGET_TYPE_LABELS: Record<string, string> = {
  USER: "Thành viên",
  ORGANIZATION: "Tổ chức",
  DEPARTMENT: "Phòng ban",
  DOCUMENT: "Tài liệu",
  CHANGE_PROPOSAL: "Đề xuất chỉnh sửa",
};

const TARGET_TYPE_OPTIONS = Object.keys(TARGET_TYPE_LABELS);

/** Tab Nhật ký Kiểm toán bất biến. */
export function AuditLogsTab() {
  const { user } = useAuth();

  const [actionFilter, setActionFilter] = useState("");
  const [targetTypeFilter, setTargetTypeFilter] = useState("");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [page, setPage] = useState(0);
  const pageSize = 15;

  const [data, setData] = useState<PagedResponse<AuditLogItem> | null>(null);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const loadLogs = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const fromIso = fromDate ? new Date(`${fromDate}T00:00:00+07:00`).toISOString() : undefined;
      const toIso = toDate ? new Date(`${toDate}T23:59:59+07:00`).toISOString() : undefined;

      const result = await listAuditLogsApi({
        action: actionFilter || undefined,
        targetType: targetTypeFilter || undefined,
        from: fromIso,
        to: toIso,
        page,
        size: pageSize,
      });
      setData(result);
    } catch (err) {
      setError(err);
    } finally {
      setLoading(false);
    }
  }, [actionFilter, targetTypeFilter, fromDate, toDate, page]);

  useEffect(() => {
    void loadLogs();
  }, [loadLogs]);

  function handleResetFilters() {
    setActionFilter("");
    setTargetTypeFilter("");
    setFromDate("");
    setToDate("");
    setPage(0);
  }

  async function handleExportCsv() {
    setExporting(true);
    setError(null);
    try {
      const fromIso = fromDate ? new Date(`${fromDate}T00:00:00+07:00`).toISOString() : undefined;
      const toIso = toDate ? new Date(`${toDate}T23:59:59+07:00`).toISOString() : undefined;
      await exportAuditLogsCsvApi({
        action: actionFilter || undefined,
        targetType: targetTypeFilter || undefined,
        from: fromIso,
        to: toIso,
      });
    } catch (err) {
      setError(err);
    } finally {
      setExporting(false);
    }
  }

  return (
    <div className="space-y-5">
      {/* Tiêu đề & huy hiệu bất biến */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-lg font-semibold text-ink">Nhật ký Kiểm toán</h2>
            <StatusBadge variant="ai">
              <Lock className="w-3 h-3" />
              <span>Bất biến · Bảo vệ dữ liệu nhạy cảm</span>
            </StatusBadge>
          </div>
          <p className="text-xs text-ink-muted mt-1">
            {user?.role === "COMPANY_ADMIN"
              ? "Ghi nhận đầy đủ mọi hoạt động quan trọng trong tổ chức và không thể chỉnh sửa."
              : "Hiển thị lịch sử hoạt động trong phạm vi các phòng ban bạn phụ trách."}
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto">
          {user?.role === "COMPANY_ADMIN" && (
            <button
              type="button"
              disabled={exporting}
              onClick={() => void handleExportCsv()}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs font-semibold disabled:opacity-50 transition-colors"
            >
              {exporting ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Download className="w-3.5 h-3.5" />
              )}
              <span>{exporting ? "Đang xuất..." : "Xuất CSV"}</span>
            </button>
          )}
          <button
            type="button"
            onClick={() => void loadLogs()}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink transition-colors"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? "animate-spin" : ""}`} />
            <span>Làm mới</span>
          </button>
        </div>
      </div>

      {/* Thanh bộ lọc */}
      <div className="p-4 rounded-2xl border border-line/80 bg-white/85 backdrop-blur-sm shadow-[0_6px_24px_-14px_rgba(28,25,23,0.07)] grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3 items-end">
        <div className="space-y-1">
          <label className="block text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
            Hành động
          </label>
          <select
            value={actionFilter}
            onChange={(e) => {
              setActionFilter(e.target.value);
              setPage(0);
            }}
            className="w-full rounded-xl border border-line bg-canvas px-3 py-2 text-xs text-ink"
          >
            <option value="">Tất cả hành động</option>
            {ACTION_OPTIONS.map((action) => (
              <option key={action} value={action}>
                {formatAuditAction(action)}
              </option>
            ))}
          </select>
        </div>

        <div className="space-y-1">
          <label className="block text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
            Loại đối tượng
          </label>
          <select
            value={targetTypeFilter}
            onChange={(e) => {
              setTargetTypeFilter(e.target.value);
              setPage(0);
            }}
            className="w-full rounded-xl border border-line bg-canvas px-3 py-2 text-xs text-ink"
          >
            <option value="">Tất cả đối tượng</option>
            {TARGET_TYPE_OPTIONS.map((t) => (
              <option key={t} value={t}>
                {TARGET_TYPE_LABELS[t]}
              </option>
            ))}
          </select>
        </div>

        <div className="space-y-1">
          <label className="block text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
            Từ ngày
          </label>
          <input
            type="date"
            value={fromDate}
            onChange={(e) => {
              setFromDate(e.target.value);
              setPage(0);
            }}
            className="w-full rounded-xl border border-line bg-canvas px-3 py-2 text-xs text-ink"
          />
        </div>

        <div className="space-y-1">
          <label className="block text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
            Đến ngày
          </label>
          <input
            type="date"
            value={toDate}
            onChange={(e) => {
              setToDate(e.target.value);
              setPage(0);
            }}
            className="w-full rounded-xl border border-line bg-canvas px-3 py-2 text-xs text-ink"
          />
        </div>

        <button
          type="button"
          onClick={handleResetFilters}
          className="inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-xl border border-line bg-canvas hover:bg-surface-container text-xs font-medium text-ink transition-colors"
        >
          <RotateCcw className="w-3.5 h-3.5" />
          <span>Xóa bộ lọc</span>
        </button>
      </div>

      {error !== null && <ErrorBanner error={error} onDismiss={() => setError(null)} />}

      {/* Bảng dữ liệu nhật ký */}
      {loading ? (
        <LoadingState message="Đang tải Nhật ký Kiểm toán..." />
      ) : !data || data.items.length === 0 ? (
        <EmptyState
          title="Không có bản ghi nào khớp bộ lọc"
          description="Thử mở rộng khoảng thời gian hoặc chọn 'Tất cả hành động' để xem lịch sử hoạt động của tổ chức."
          action={
            <button
              type="button"
              onClick={handleResetFilters}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-line bg-canvas text-xs font-medium text-ink hover:bg-sidebar"
            >
              <Filter className="w-3.5 h-3.5" />
              <span>Đặt lại bộ lọc</span>
            </button>
          }
        />
      ) : (
        <div className="space-y-3">
          <div className="rounded-2xl border border-line/80 overflow-hidden bg-white/95 shadow-[0_12px_32px_-16px_rgba(28,25,23,0.08)]">
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-sidebar border-b border-line text-xs uppercase text-ink-muted">
                  <tr>
                    <th className="px-4 py-3 font-semibold">Thời gian</th>
                    <th className="px-4 py-3 font-semibold">Người thực hiện</th>
                    <th className="px-4 py-3 font-semibold">Hoạt động</th>
                    <th className="px-4 py-3 font-semibold">Đối tượng</th>
                    <th className="px-4 py-3 font-semibold text-right">Chi tiết</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {data.items.map((log) => {
                    const isExpanded = expandedId === log.id;
                    const hasMetadata =
                      log.metadata && Object.keys(log.metadata).length > 0;
                    return (
                      <tr
                        key={log.id}
                        className="hover:bg-sidebar/50 transition-colors align-top"
                      >
                        <td className="px-4 py-3.5 text-xs font-mono text-ink-muted whitespace-nowrap">
                          {formatDateTimeVn(log.createdAt)}
                        </td>
                        <td className="px-4 py-3.5">
                          <div className="text-xs font-medium text-ink">
                            {log.actorFullName || "Hệ thống"}
                          </div>
                          {log.actorEmail && (
                            <div className="text-[11px] text-ink-muted">{log.actorEmail}</div>
                          )}
                        </td>
                        <td className="px-4 py-3.5">
                          <StatusBadge
                            variant={
                              log.action.includes("FAILED") ||
                              log.action.includes("LOCKED") ||
                              log.action.includes("BLOCKED") ||
                              log.action.includes("DEACTIVATE") ||
                              log.action.includes("DELETE")
                                ? "danger"
                                : log.action.includes("UPDATE") ||
                                    log.action.includes("CHANGE")
                                  ? "warning"
                                  : "neutral"
                            }
                          >
                            {formatAuditAction(log.action)}
                          </StatusBadge>
                        </td>
                        <td className="px-4 py-3.5 text-xs">
                          <div className="font-medium text-ink">
                            {log.targetType
                              ? (TARGET_TYPE_LABELS[log.targetType] ?? log.targetType)
                              : "—"}
                          </div>
                        </td>
                        <td className="px-4 py-3.5 text-right">
                          {hasMetadata ? (
                            <div className="inline-flex flex-col items-end gap-2">
                              <button
                                type="button"
                                onClick={() =>
                                  setExpandedId(isExpanded ? null : log.id)
                                }
                                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-line text-xs text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
                              >
                                <Eye className="w-3.5 h-3.5" />
                                <span>{isExpanded ? "Thu gọn" : "Xem chi tiết"}</span>
                              </button>
                              {isExpanded && (
                                <pre className="animate-pop-in text-left p-2.5 rounded-xl bg-sidebar border border-line text-[11px] font-mono text-ink max-w-xs overflow-x-auto">
                                  {JSON.stringify(log.metadata, null, 2)}
                                </pre>
                              )}
                            </div>
                          ) : (
                            <span className="text-xs text-ink-muted">—</span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {/* Điều khiển phân trang */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs text-ink-muted px-1">
            <span>
              Tổng cộng <strong className="text-ink">{data.totalElements}</strong> bản ghi ·
              Trang <strong className="text-ink">{data.page + 1}</strong> /{" "}
              {Math.max(data.totalPages, 1)}
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={page <= 0}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-line bg-canvas text-ink hover:bg-sidebar disabled:opacity-40 transition-colors"
              >
                <ChevronLeft className="w-3.5 h-3.5" />
                <span>Trang trước</span>
              </button>
              <button
                type="button"
                disabled={page + 1 >= data.totalPages}
                onClick={() => setPage((p) => p + 1)}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-line bg-canvas text-ink hover:bg-sidebar disabled:opacity-40 transition-colors"
              >
                <span>Trang sau</span>
                <ChevronRight className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
