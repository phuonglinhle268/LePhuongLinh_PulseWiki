/**
 * Trang Sức khỏe Tri thức (/health) — KAN-55 (UC-19).
 * Hiển thị 4 thẻ KPI thời gian thực, hàng đợi Knowledge Gap (Resolve/Dismiss)
 * và danh sách tài liệu lỗi/chờ lập chỉ mục AI (Retry Index).
 */

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { Link } from "react-router-dom";
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  ExternalLink,
  FileWarning,
  GitPullRequest,
  HelpCircle,
  RefreshCw,
  Search,
  ShieldCheck,
  X,
} from "lucide-react";
import { listDocuments, retryDocumentIndex } from "../../api/document.api";
import {
  dismissKnowledgeGap,
  getHealthDashboard,
  listKnowledgeGaps,
  resolveKnowledgeGap,
} from "../../api/quality.api";
import { EmptyState } from "../../components/common/EmptyState";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import { SuccessBanner } from "../../components/common/SuccessBanner";
import { useAuth } from "../../hooks/useAuth";
import type { DocumentSummary } from "../../types/document.types";
import type {
  HealthDashboardResponse,
  KnowledgeGapItem,
} from "../../types/quality.types";
import { formatDateTimeVn } from "../../utils/format";

type GapTabStatus = "OPEN" | "RESOLVED" | "DISMISSED";

const GAP_TABS: { status: GapTabStatus; label: string }[] = [
  { status: "OPEN", label: "Đang mở" },
  { status: "RESOLVED", label: "Đã giải quyết" },
  { status: "DISMISSED", label: "Đã đóng" },
];

export function HealthDashboardPage() {
  const { departments } = useAuth();
  const departmentNameMap = new Map(departments.map((d) => [d.id, d.name]));

  const [health, setHealth] = useState<HealthDashboardResponse | null>(null);
  const [gaps, setGaps] = useState<KnowledgeGapItem[]>([]);
  const [gapTab, setGapTab] = useState<GapTabStatus>("OPEN");
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [retryingDocId, setRetryingDocId] = useState<string | null>(null);

  // Modal Giải quyết Knowledge Gap bằng tài liệu
  const [resolveTarget, setResolveTarget] = useState<KnowledgeGapItem | null>(null);
  const [availableDocs, setAvailableDocs] = useState<DocumentSummary[]>([]);
  const [docSearchQuery, setDocSearchQuery] = useState("");
  const [loadingDocs, setLoadingDocs] = useState(false);
  const [selectedDoc, setSelectedDoc] = useState<DocumentSummary | null>(null);
  const [resolveDocError, setResolveDocError] = useState<string | null>(null);
  const [submittingResolve, setSubmittingResolve] = useState(false);

  // Modal Đóng Knowledge Gap kèm lý do
  const [dismissTarget, setDismissTarget] = useState<KnowledgeGapItem | null>(null);
  const [dismissReason, setDismissReason] = useState("");
  const [dismissReasonError, setDismissReasonError] = useState<string | null>(null);
  const [submittingDismiss, setSubmittingDismiss] = useState(false);

  const loadDashboard = useCallback(
    async (silent = false) => {
      if (silent) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);
      try {
        const [healthRes, gapsRes] = await Promise.all([
          getHealthDashboard(),
          listKnowledgeGaps(gapTab),
        ]);
        setHealth(healthRes);
        setGaps(gapsRes);
      } catch (err) {
        setError(err);
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [gapTab]
  );

  useEffect(() => {
    void loadDashboard(false);
  }, [loadDashboard]);

  async function handleRetryIndex(documentId: string, title: string) {
    setError(null);
    setNotice(null);
    setRetryingDocId(documentId);
    try {
      const res = await retryDocumentIndex(documentId);
      setNotice(res.message || `Đã gửi yêu cầu lập chỉ mục lại cho "${title}".`);
      await loadDashboard(true);
    } catch (err) {
      setError(err);
    } finally {
      setRetryingDocId(null);
    }
  }

  function openResolveModal(gap: KnowledgeGapItem) {
    setResolveTarget(gap);
    setSelectedDoc(null);
    setDocSearchQuery("");
    setResolveDocError(null);
  }

  function closeResolveModal() {
    if (submittingResolve) return;
    setResolveTarget(null);
    setSelectedDoc(null);
    setDocSearchQuery("");
    setResolveDocError(null);
  }

  useEffect(() => {
    if (!resolveTarget) return;
    let cancelled = false;
    const keyword = docSearchQuery.trim();
    const timer = window.setTimeout(async () => {
      setLoadingDocs(true);
      try {
        const res = await listDocuments({
          search: keyword || undefined,
          size: keyword ? 15 : 5,
        });
        if (cancelled) return;
        const activeDocs = res.items.filter(
          (d) => d.status !== "ARCHIVED" && d.status !== "DELETED"
        );
        setAvailableDocs(activeDocs);
      } catch (err) {
        if (!cancelled) setError(err);
      } finally {
        if (!cancelled) setLoadingDocs(false);
      }
    }, keyword ? 250 : 0);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [resolveTarget, docSearchQuery]);

  async function handleConfirmResolve(event: FormEvent) {
    event.preventDefault();
    if (!resolveTarget) return;
    if (!selectedDoc) {
      setResolveDocError("Vui lòng tìm hoặc chọn một tài liệu để gắn xử lý khoảng trống tri thức.");
      return;
    }
    setResolveDocError(null);
    setSubmittingResolve(true);
    setError(null);
    try {
      await resolveKnowledgeGap(resolveTarget.id, selectedDoc.id);
      setNotice("Đã đánh dấu khoảng trống tri thức là Đã giải quyết.");
      setResolveTarget(null);
      await loadDashboard(true);
    } catch (err) {
      setError(err);
    } finally {
      setSubmittingResolve(false);
    }
  }

  function openDismissModal(gap: KnowledgeGapItem) {
    setDismissTarget(gap);
    setDismissReason("");
    setDismissReasonError(null);
  }

  async function handleConfirmDismiss(event: FormEvent) {
    event.preventDefault();
    if (!dismissTarget) return;
    const trimmed = dismissReason.trim();
    if (!trimmed) {
      setDismissReasonError("Vui lòng nhập lý do đóng câu hỏi này.");
      return;
    }
    if (trimmed.length < 5) {
      setDismissReasonError("Lý do đóng cần tối thiểu 5 ký tự.");
      return;
    }
    setDismissReasonError(null);
    setSubmittingDismiss(true);
    setError(null);
    try {
      await dismissKnowledgeGap(dismissTarget.id, trimmed);
      setNotice("Đã đóng khoảng trống tri thức.");
      setDismissTarget(null);
      await loadDashboard(true);
    } catch (err) {
      setError(err);
    } finally {
      setSubmittingDismiss(false);
    }
  }

  if (loading && !health) {
    return <LoadingState message="Đang tổng hợp số liệu sức khỏe tri thức..." />;
  }

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-brand">
            <Activity className="w-4 h-4" />
            <span>Quản trị chất lượng tri thức</span>
          </div>
          <h1 className="mt-1 text-2xl font-bold text-ink tracking-tight">Sức khỏe tri thức</h1>
          <p className="mt-1 text-sm text-ink-muted">
            Theo dõi tỷ lệ tài liệu đã xác thực, khoảng trống tri thức từ AI và các tài liệu cần lập chỉ mục lại.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <Link
            to="/triage"
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-semibold text-ink transition-colors"
          >
            <GitPullRequest className="w-4 h-4 text-brand" />
            <span>Duyệt đề xuất &amp; Triage</span>
          </Link>
          <button
            type="button"
            disabled={refreshing}
            onClick={() => void loadDashboard(true)}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs font-semibold disabled:opacity-50 transition-colors"
          >
            <RefreshCw className={`w-4 h-4 ${refreshing ? "animate-spin" : ""}`} />
            <span>{refreshing ? "Đang làm mới..." : "Làm mới số liệu"}</span>
          </button>
        </div>
      </div>

      {error !== null && <ErrorBanner error={error} onDismiss={() => setError(null)} />}
      <SuccessBanner message={notice} onDismiss={() => setNotice(null)} />

      {/* 4 Thẻ KPI */}
      {health && (
        <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
          {/* KPI 1: Tỷ lệ tài liệu đã xác thực */}
          <div className="rounded-2xl border border-line bg-canvas p-5 space-y-3">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-ink-muted">Tài liệu đã xác thực</span>
              <div className="w-8 h-8 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
                <ShieldCheck className="w-4 h-4" />
              </div>
            </div>
            <div className="flex items-baseline gap-2">
              <span className="text-3xl font-bold text-ink">{health.verifiedPercentage}%</span>
              <span className="text-xs text-ink-muted">
                ({health.verifiedDocuments}/{health.totalActiveDocuments} tài liệu)
              </span>
            </div>
            <div className="w-full h-2 rounded-full bg-sidebar overflow-hidden">
              <div
                className="h-full rounded-full bg-emerald-500 transition-all duration-300"
                style={{ width: `${Math.min(100, Math.max(0, health.verifiedPercentage))}%` }}
              />
            </div>
          </div>

          {/* KPI 2: Đề xuất chờ duyệt */}
          <Link
            to="/triage"
            className="rounded-2xl border border-line bg-canvas p-5 space-y-3 hover:border-brand/40 transition-colors block"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-ink-muted">Đề xuất chờ duyệt</span>
              <div className="w-8 h-8 rounded-xl bg-brand-soft text-brand flex items-center justify-center">
                <GitPullRequest className="w-4 h-4" />
              </div>
            </div>
            <div className="text-3xl font-bold text-ink">{health.pendingProposalsCount}</div>
            <p className="text-xs text-ink-muted">
              Bấm để xem và duyệt các đề xuất cập nhật tài liệu
            </p>
          </Link>

          {/* KPI 3: Cần rà soát & Mâu thuẫn */}
          <Link
            to="/documents?status=NEEDS_REVIEW"
            className="rounded-2xl border border-line bg-canvas p-5 space-y-3 hover:border-amber-300 transition-colors block"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-ink-muted">Cần rà soát &amp; Mâu thuẫn</span>
              <div className="w-8 h-8 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center">
                <AlertTriangle className="w-4 h-4" />
              </div>
            </div>
            <div className="text-3xl font-bold text-ink">
              {health.needsReviewCount + health.conflictCount}
            </div>
            <p className="text-xs text-ink-muted">
              {health.needsReviewCount} cần rà soát · {health.conflictCount} mâu thuẫn
            </p>
          </Link>

          {/* KPI 4: Khoảng trống tri thức mở */}
          <div className="rounded-2xl border border-line bg-canvas p-5 space-y-3">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-ink-muted">Khoảng trống tri thức mở</span>
              <div className="w-8 h-8 rounded-xl bg-ai-soft text-ai flex items-center justify-center">
                <HelpCircle className="w-4 h-4" />
              </div>
            </div>
            <div className="text-3xl font-bold text-ink">{health.openKnowledgeGapsCount}</div>
            <p className="text-xs text-ink-muted">
              Câu hỏi AI chưa đủ tài liệu căn cứ để trả lời
            </p>
          </div>
        </div>
      )}

      {/* 2 Hàng đợi vận hành */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-6 items-start">
        {/* Cột trái (7/12): Hàng đợi Knowledge Gaps */}
        <section className="xl:col-span-7 rounded-2xl border border-line bg-canvas overflow-hidden">
          <div className="px-5 py-4 border-b border-line flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 bg-sidebar/40">
            <div>
              <h2 className="text-base font-semibold text-ink">Hàng đợi Khoảng trống Tri thức</h2>
              <p className="text-xs text-ink-muted">
                Các câu hỏi nhân viên hỏi nhưng chưa có tài liệu xác thực tương ứng
              </p>
            </div>
            <div className="flex items-center gap-1.5">
              {GAP_TABS.map((tab) => (
                <button
                  key={tab.status}
                  type="button"
                  onClick={() => setGapTab(tab.status)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-semibold transition-colors ${gapTab === tab.status
                    ? "bg-brand-soft text-brand"
                    : "text-ink-muted hover:bg-canvas hover:text-ink"
                    }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>
          </div>

          <div className="divide-y divide-line">
            {gaps.length === 0 ? (
              <div className="p-6">
                <EmptyState
                  title={
                    gapTab === "OPEN"
                      ? "Không có khoảng trống tri thức nào đang mở"
                      : "Chưa có mục nào trong trạng thái này"
                  }
                  description="Khi nhân viên hỏi câu chưa có trong kho Wiki, hệ thống sẽ tự ghi nhận tại đây."
                />
              </div>
            ) : (
              gaps.map((gap) => (
                <div key={gap.id} className="p-5 space-y-3 hover:bg-sidebar/30 transition-colors">
                  <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-3">
                    <div className="space-y-1.5 min-w-0">
                      <p className="text-sm font-semibold text-ink leading-relaxed">
                        {gap.question}
                      </p>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                        <span className="px-2 py-0.5 rounded-md bg-ai-soft text-ai font-semibold">
                          Hỏi {gap.frequency} lần
                        </span>
                        {gap.departmentId && (
                          <span>
                            Phòng ban: {departmentNameMap.get(gap.departmentId) ?? "Nội bộ"}
                          </span>
                        )}
                        <span>•</span>
                        <span>Ghi nhận: {formatDateTimeVn(gap.createdAt)}</span>
                      </div>
                    </div>

                    {gap.status === "OPEN" && (
                      <div className="flex items-center gap-2 shrink-0">
                        <button
                          type="button"
                          onClick={() => void openResolveModal(gap)}
                          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold transition-colors"
                        >
                          <CheckCircle2 className="w-3.5 h-3.5" />
                          <span>Gắn tài liệu xử lý</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => openDismissModal(gap)}
                          className="px-3 py-1.5 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink-muted hover:text-ink transition-colors"
                        >
                          Đóng
                        </button>
                      </div>
                    )}
                  </div>

                  {gap.status === "RESOLVED" && gap.resolvedDocumentId && (
                    <div className="text-xs text-emerald-700 flex items-center gap-1.5">
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Đã xử lý bằng tài liệu:</span>
                      <Link
                        to={`/documents/${gap.resolvedDocumentId}`}
                        className="font-semibold text-brand hover:underline inline-flex items-center gap-1"
                      >
                        <span>Mở tài liệu</span>
                        <ExternalLink className="w-3 h-3" />
                      </Link>
                    </div>
                  )}

                  {gap.status === "DISMISSED" && gap.dismissReason && (
                    <div className="text-xs text-ink-muted bg-sidebar/60 rounded-xl px-3 py-2 border border-line/70">
                      <strong className="text-ink">Lý do đóng:</strong> {gap.dismissReason}
                    </div>
                  )}
                </div>
              ))
            )}
          </div>
        </section>

        {/* Cột phải (5/12): Tài liệu lỗi / chờ lập chỉ mục AI */}
        <section className="xl:col-span-5 rounded-2xl border border-line bg-canvas overflow-hidden">
          <div className="px-5 py-4 border-b border-line bg-sidebar/40">
            <h2 className="text-base font-semibold text-ink">Hàng đợi Lập chỉ mục AI</h2>
            <p className="text-xs text-ink-muted">
              Tài liệu ở trạng thái Lỗi hoặc Đang chờ lập chỉ mục Vector AI
            </p>
          </div>

          <div className="divide-y divide-line">
            {!health || health.failedIndexDocuments.length === 0 ? (
              <div className="p-6">
                <EmptyState
                  title="Tất cả tài liệu đã lập chỉ mục ổn định"
                  description="Hiện không có tài liệu nào gặp lỗi hoặc bị kẹt trong hàng đợi lập chỉ mục AI."
                />
              </div>
            ) : (
              health.failedIndexDocuments.map((doc) => {
                const isFailed = doc.indexStatus === "FAILED";
                const isRetrying = retryingDocId === doc.id;
                return (
                  <div
                    key={doc.id}
                    className="p-4 flex items-center justify-between gap-3 hover:bg-sidebar/30 transition-colors"
                  >
                    <div className="min-w-0 space-y-1">
                      <Link
                        to={`/documents/${doc.id}`}
                        className="text-sm font-semibold text-ink hover:text-brand transition-colors flex items-center gap-1.5 truncate"
                      >
                        <FileWarning
                          className={`w-4 h-4 shrink-0 ${isFailed ? "text-red-500" : "text-amber-500"
                            }`}
                        />
                        <span className="truncate">{doc.title}</span>
                      </Link>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                        <StatusBadge variant={isFailed ? "danger" : "warning"}>
                          {isFailed ? "Lỗi lập chỉ mục" : "Đang chờ chỉ mục"}
                        </StatusBadge>
                        <span>{formatDateTimeVn(doc.updatedAt)}</span>
                      </div>
                    </div>

                    <button
                      type="button"
                      disabled={isRetrying}
                      onClick={() => void handleRetryIndex(doc.id, doc.title)}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-brand/40 bg-brand-soft/60 hover:bg-brand-soft text-brand text-xs font-semibold shrink-0 disabled:opacity-50 transition-colors"
                    >
                      <RefreshCw className={`w-3.5 h-3.5 ${isRetrying ? "animate-spin" : ""}`} />
                      <span>{isRetrying ? "Đang thử..." : "Thử lại"}</span>
                    </button>
                  </div>
                );
              })
            )}
          </div>
        </section>
      </div>

      {/* Modal Gắn tài liệu giải quyết Knowledge Gap */}
      {resolveTarget &&
        createPortal(
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="resolve-gap-title"
            onClick={(e) => {
              if (e.target === e.currentTarget) {
                closeResolveModal();
              }
            }}
            className="fixed inset-0 z-[100] bg-ink/50 backdrop-blur-[2px] flex items-center justify-center p-4"
          >
            <div className="w-full max-w-xl rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden animate-pop-in">
              <div className="px-6 py-4 border-b border-line flex items-center justify-between bg-sidebar/50">
                <h3 id="resolve-gap-title" className="font-semibold text-base text-ink">
                  Gắn tài liệu giải quyết khoảng trống tri thức
                </h3>
                <button
                  type="button"
                  onClick={closeResolveModal}
                  className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-sidebar"
                  aria-label="Đóng"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <form onSubmit={handleConfirmResolve} className="p-6 space-y-4">
                <div className="rounded-xl bg-sidebar/60 border border-line p-3.5 text-sm text-ink">
                  <span className="text-xs font-semibold text-ink-muted block mb-1">Câu hỏi:</span>
                  {resolveTarget.question}
                </div>

                <div className="space-y-2.5">
                  <label className="block text-xs font-semibold text-ink">
                    Chọn tài liệu đáp ứng <span className="text-red-500">*</span>
                  </label>

                  {/* Ô tìm kiếm tài liệu theo tên */}
                  <div className="relative">
                    <Search className="w-4 h-4 text-ink-muted absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                    <input
                      type="text"
                      value={docSearchQuery}
                      onChange={(e) => setDocSearchQuery(e.target.value)}
                      placeholder="Nhập tên tài liệu cần tìm (hoặc chọn nhanh bên dưới)..."
                      className="w-full pl-9 pr-9 py-2.5 rounded-xl border border-line bg-canvas text-sm focus:outline-none focus:border-brand"
                    />
                    {docSearchQuery && (
                      <button
                        type="button"
                        onClick={() => setDocSearchQuery("")}
                        aria-label="Xóa từ khóa tìm kiếm"
                        className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 rounded-md text-ink-muted hover:text-ink hover:bg-sidebar"
                      >
                        <X className="w-3.5 h-3.5" />
                      </button>
                    )}
                  </div>

                  {/* Nhãn gợi ý nhanh / kết quả */}
                  <div className="flex items-center justify-between text-[11px] text-ink-muted">
                    <span>
                      {docSearchQuery.trim()
                        ? `Kết quả tìm kiếm (${availableDocs.length})`
                        : "Gợi ý nhanh (5 tài liệu cập nhật gần đây)"}
                    </span>
                    {loadingDocs && <span>Đang tìm...</span>}
                  </div>

                  {/* Danh sách chọn nhanh */}
                  <div
                    className={`rounded-xl border overflow-hidden divide-y divide-line max-h-56 overflow-y-auto ${resolveDocError ? "border-red-400" : "border-line"
                      }`}
                  >
                    {loadingDocs && availableDocs.length === 0 ? (
                      <p className="text-xs text-ink-muted p-3.5">Đang tải danh sách tài liệu...</p>
                    ) : availableDocs.length === 0 ? (
                      <p className="text-xs text-ink-muted p-3.5">
                        {docSearchQuery.trim()
                          ? "Không tìm thấy tài liệu phù hợp với từ khóa."
                          : "Chưa có tài liệu nào. Bạn có thể tạo tài liệu mới trong Kho Wiki nội bộ trước."}
                      </p>
                    ) : (
                      availableDocs.map((d) => {
                        const isSelected = selectedDoc?.id === d.id;
                        return (
                          <div
                            key={d.id}
                            role="button"
                            tabIndex={0}
                            onClick={() => {
                              setSelectedDoc(d);
                              if (resolveDocError) setResolveDocError(null);
                            }}
                            onKeyDown={(e) => {
                              if (e.key === "Enter" || e.key === " ") {
                                e.preventDefault();
                                setSelectedDoc(d);
                                if (resolveDocError) setResolveDocError(null);
                              }
                            }}
                            className={`w-full text-left px-3.5 py-2.5 flex items-center justify-between gap-3 cursor-pointer transition-colors ${
                              isSelected
                                ? "bg-emerald-50/80 text-emerald-950"
                                : "bg-canvas hover:bg-sidebar/50 text-ink"
                            }`}
                          >
                            <div className="min-w-0">
                              <div className="text-sm font-medium truncate">{d.title}</div>
                              <div className="text-[11px] text-ink-muted">
                                {d.versionLabel} • {departmentNameMap.get(d.departmentId) ?? "Nội bộ"}
                              </div>
                            </div>
                            {isSelected && (
                              <div className="inline-flex items-center gap-1 shrink-0">
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-md bg-emerald-100 text-emerald-800 text-[11px] font-semibold">
                                  <CheckCircle2 className="w-3 h-3" />
                                  <span>Đã chọn</span>
                                </span>
                                <button
                                  type="button"
                                  aria-label="Bỏ chọn tài liệu"
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    setSelectedDoc(null);
                                  }}
                                  className="p-1 rounded-md text-emerald-700 hover:text-emerald-950 hover:bg-emerald-200/60 transition-colors"
                                >
                                  <X className="w-3.5 h-3.5" />
                                </button>
                              </div>
                            )}
                          </div>
                        );
                      })
                    )}
                  </div>

                  {resolveDocError && (
                    <p className="mt-1 text-xs text-red-600">{resolveDocError}</p>
                  )}
                </div>

                <div className="flex justify-end gap-2.5 pt-1">
                  <button
                    type="button"
                    disabled={submittingResolve}
                    onClick={closeResolveModal}
                    className="px-4 py-2 rounded-xl border border-line text-xs font-medium text-ink hover:bg-sidebar"
                  >
                    Hủy
                  </button>
                  <button
                    type="submit"
                    disabled={submittingResolve}
                    className="px-4 py-2 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold disabled:opacity-50"
                  >
                    {submittingResolve ? "Đang lưu..." : "Xác nhận giải quyết"}
                  </button>
                </div>
              </form>
            </div>
          </div>,
          document.body
        )}

      {/* Modal Đóng Knowledge Gap kèm lý do */}
      {dismissTarget &&
        createPortal(
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="dismiss-gap-title"
            onClick={(e) => {
              if (e.target === e.currentTarget && !submittingDismiss) {
                setDismissTarget(null);
              }
            }}
            className="fixed inset-0 z-[100] bg-ink/50 backdrop-blur-[2px] flex items-center justify-center p-4"
          >
            <div className="w-full max-w-lg rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden animate-pop-in">
              <div className="px-6 py-4 border-b border-line flex items-center justify-between bg-sidebar/50">
                <h3 id="dismiss-gap-title" className="font-semibold text-base text-ink">
                  Đóng khoảng trống tri thức
                </h3>
                <button
                  type="button"
                  onClick={() => !submittingDismiss && setDismissTarget(null)}
                  className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-sidebar"
                  aria-label="Đóng"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <form onSubmit={handleConfirmDismiss} className="p-6 space-y-4">
                <div className="rounded-xl bg-sidebar/60 border border-line p-3.5 text-sm text-ink">
                  <span className="text-xs font-semibold text-ink-muted block mb-1">Câu hỏi:</span>
                  {dismissTarget.question}
                </div>

                <div>
                  <label className="block text-xs font-semibold text-ink mb-1.5">
                    Lý do đóng <span className="text-red-500">*</span>
                  </label>
                  <textarea
                    rows={4}
                    value={dismissReason}
                    onChange={(e) => {
                      setDismissReason(e.target.value);
                      if (dismissReasonError) setDismissReasonError(null);
                    }}
                    placeholder="Ví dụ: Câu hỏi nằm ngoài phạm vi tài liệu nội bộ công ty..."
                    className={`w-full px-3.5 py-2.5 rounded-xl border bg-canvas text-sm focus:outline-none ${dismissReasonError
                      ? "border-red-400 focus:border-red-500"
                      : "border-line focus:border-brand"
                      }`}
                  />
                  {dismissReasonError && (
                    <p className="mt-1 text-xs text-red-600">{dismissReasonError}</p>
                  )}
                </div>

                <div className="flex justify-end gap-2.5 pt-1">
                  <button
                    type="button"
                    disabled={submittingDismiss}
                    onClick={() => setDismissTarget(null)}
                    className="px-4 py-2 rounded-xl border border-line text-xs font-medium text-ink hover:bg-sidebar"
                  >
                    Hủy
                  </button>
                  <button
                    type="submit"
                    disabled={submittingDismiss}
                    className="px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs font-semibold disabled:opacity-50"
                  >
                    {submittingDismiss ? "Đang đóng..." : "Xác nhận đóng"}
                  </button>
                </div>
              </form>
            </div>
          </div>,
          document.body
        )}
    </div>
  );
}
