/**
 * Trang Duyệt Change Proposal & Auto-Triage (`KAN-54`, `UC-16`, `UC-17`):
 * - Lọc đề xuất theo trạng thái (Chờ duyệt, Cần đối chiếu lại, Đã duyệt, Đã từ chối).
 * - Duyệt hàng loạt (Batch Approve), Phê duyệt / Chỉnh sửa & Duyệt, Từ chối (lý do >= 10 ký tự).
 * - Xử lý trạng thái nền cũ (STALE) với nút Tái đối chiếu trên phiên bản mới.
 * - Hoàn tác 1 chạm (1-Click Rollback) về phiên bản gốc cho đề xuất vừa duyệt.
 * - Công cụ Quét mâu thuẫn nội dung mới (Check Impact).
 */

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import {
  AlertTriangle,
  CheckCircle2,
  ExternalLink,
  GitPullRequest,
  Loader2,
  RefreshCw,
  RotateCcw,
  ShieldAlert,
  Sparkles,
  X,
  XCircle,
} from "lucide-react";
import {
  approveChangeProposal,
  batchApproveProposals,
  checkImpact,
  listChangeProposals,
  recheckChangeProposal,
  rejectChangeProposal,
} from "../../api/quality.api";
import { getDocumentDetail, rollbackDocumentVersion } from "../../api/document.api";
import { useAuth } from "../../hooks/useAuth";
import { formatDateTimeVn } from "../../utils/format";
import { EmptyState } from "../../components/common/EmptyState";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import { SuccessBanner } from "../../components/common/SuccessBanner";
import type { ChangeProposalItem, ProposalStatus, ProposalType } from "../../types/quality.types";

const STATUS_TABS: { value: ProposalStatus; label: string }[] = [
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "STALE", label: "Nền cũ (Cần đối chiếu)" },
  { value: "APPROVED", label: "Đã duyệt" },
  { value: "REJECTED", label: "Đã từ chối" },
];

const PROPOSAL_TYPE_LABELS: Record<ProposalType, string> = {
  CONFLICT: "Mâu thuẫn nội dung",
  OUTDATED: "Thông tin lỗi thời",
  UPDATE_SUGGESTION: "Đề xuất cập nhật",
};

/** Trang Duyệt Change Proposal & Auto-Triage. */
export function ProposalsTriagePage() {
  const { user } = useAuth();
  const canApprove = user?.role === "COMPANY_ADMIN" || user?.role === "DOC_OWNER";

  const [statusFilter, setStatusFilter] = useState<ProposalStatus>("PENDING");
  const [proposals, setProposals] = useState<ChangeProposalItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [rolledBackDocId, setRolledBackDocId] = useState<string | null>(null);

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [checkedIds, setCheckedIds] = useState<string[]>([]);

  const [editedContent, setEditedContent] = useState("");
  const [useEditedContent, setUseEditedContent] = useState(false);
  const [reviewNote, setReviewNote] = useState("");
  const [rejectReason, setRejectReason] = useState("");
  const [submitting, setSubmitting] = useState(false);

  // Công cụ Quét mâu thuẫn mới (Check Impact)
  const [impactOpen, setImpactOpen] = useState(false);
  const [impactTitle, setImpactTitle] = useState("");
  const [impactText, setImpactText] = useState("");
  const [impactScanning, setImpactScanning] = useState(false);

  const selectedProposal = proposals.find((p) => p.id === selectedId) ?? proposals[0] ?? null;

  const loadProposals = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await listChangeProposals(statusFilter);
      setProposals(data);
      setCheckedIds([]);
      setSelectedId((prev) => (data.some((item) => item.id === prev) ? prev : data[0]?.id ?? null));
    } catch (err) {
      setError(err);
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    void loadProposals();
  }, [loadProposals]);

  useEffect(() => {
    if (selectedProposal) {
      setEditedContent(selectedProposal.diffAfter || "");
      setUseEditedContent(false);
      setReviewNote("");
      setRejectReason("");
    }
  }, [selectedProposal?.id]);

  function toggleChecked(id: string) {
    setCheckedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  }

  async function handleApprove() {
    if (!selectedProposal || !canApprove || submitting) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      await approveChangeProposal(selectedProposal.id, {
        expectedLockVersion: selectedProposal.lockVersion,
        editedContent: useEditedContent && editedContent.trim() ? editedContent.trim() : null,
        reviewNote: reviewNote.trim() || null,
      });
      setNotice(`Đã phê duyệt đề xuất cho "${selectedProposal.documentTitle}" và cập nhật phiên bản mới.`);
      await loadProposals();
    } catch (err) {
      setError(err);
      await loadProposals();
    } finally {
      setSubmitting(false);
    }
  }

  async function handleBatchApprove() {
    if (checkedIds.length === 0 || !canApprove || submitting) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      const res = await batchApproveProposals({
        proposalIds: checkedIds,
        reviewNote: "Duyệt hàng loạt từ hàng đợi kiểm duyệt",
      });
      const skippedMsg =
        res.skipped.length > 0
          ? ` (${res.skipped.length} đề xuất bị bỏ qua do nền phiên bản đã thay đổi).`
          : ".";
      setNotice(`Đã duyệt thành công ${res.approvedIds.length} đề xuất${skippedMsg}`);
      await loadProposals();
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleReject() {
    if (!selectedProposal || !canApprove || submitting) return;
    if (rejectReason.trim().length < 10) {
      setError("Vui lòng nhập lý do từ chối tối thiểu 10 ký tự.");
      return;
    }
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      await rejectChangeProposal(selectedProposal.id, {
        reviewNote: rejectReason.trim(),
        expectedLockVersion: selectedProposal.lockVersion,
      });
      setNotice(`Đã từ chối đề xuất cho "${selectedProposal.documentTitle}".`);
      await loadProposals();
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleRecheck() {
    if (!selectedProposal || !canApprove || submitting) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      await recheckChangeProposal(selectedProposal.id);
      setNotice("Đã tái đối chiếu đề xuất lên phiên bản hiện hành mới nhất.");
      setStatusFilter("PENDING");
      await loadProposals();
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleOneClickRollback() {
    if (!selectedProposal || !canApprove || submitting) return;
    setSubmitting(true);
    setError(null);
    setNotice(null);
    setRolledBackDocId(null);
    try {
      const detail = await getDocumentDetail(selectedProposal.documentId);
      await rollbackDocumentVersion(
        selectedProposal.documentId,
        selectedProposal.baseVersionId,
        detail.lockVersion
      );
      setRolledBackDocId(selectedProposal.documentId);
      setNotice(
        `Đã hoàn tác tài liệu "${selectedProposal.documentTitle}" sang phiên bản mới khôi phục nội dung cũ.`
      );
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleRunCheckImpact(event: FormEvent) {
    event.preventDefault();
    if (!impactText.trim() || impactScanning) return;
    setImpactScanning(true);
    setError(null);
    setNotice(null);
    try {
      const res = await checkImpact({
        sourceTitle: impactTitle.trim() || "Thông báo thay đổi mới",
        sourceText: impactText.trim(),
      });
      setNotice(
        `Đã đối chiếu ${res.scannedDocumentsCount} tài liệu và ghi nhận ${res.proposals.length} đề xuất cần xem xét.`
      );
      setImpactOpen(false);
      setImpactTitle("");
      setImpactText("");
      setStatusFilter("PENDING");
      await loadProposals();
    } catch (err) {
      setError(err);
    } finally {
      setImpactScanning(false);
    }
  }

  return (
    <div className="space-y-5">
      {/* Đầu trang */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pb-3 border-b border-line">
        <div>
          <div className="flex items-center gap-2">
            <span className="w-8 h-8 rounded-xl bg-brand-soft text-brand flex items-center justify-center">
              <GitPullRequest className="w-4 h-4" />
            </span>
            <h1 className="text-xl font-bold text-ink">Duyệt Đề xuất &amp; Kiểm soát Mâu thuẫn</h1>
          </div>
          <p className="text-sm text-ink-muted mt-1">
            Kiểm tra đối chiếu Trước/Sau, xử lý đề xuất nền cũ và phê duyệt cập nhật phiên bản tài liệu an toàn.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {canApprove && statusFilter === "PENDING" && checkedIds.length > 0 && (
            <button
              type="button"
              onClick={() => void handleBatchApprove()}
              disabled={submitting}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-ai text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50"
            >
              <CheckCircle2 className="w-4 h-4" />
              <span>Duyệt hàng loạt ({checkedIds.length})</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => setImpactOpen((prev) => !prev)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-brand text-white text-xs font-semibold hover:bg-brand-hover transition-colors"
          >
            <Sparkles className="w-4 h-4" />
            <span>Quét mâu thuẫn mới</span>
          </button>
        </div>
      </div>

      {/* Form Quét mâu thuẫn mới */}
      {impactOpen && (
        <form
          onSubmit={handleRunCheckImpact}
          className="rounded-2xl border border-line bg-sidebar/60 p-4 space-y-3"
        >
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold text-ink">Quét tác động từ thông báo / quyết định mới</h2>
            <button
              type="button"
              onClick={() => setImpactOpen(false)}
              aria-label="Đóng biểu mẫu quét mâu thuẫn"
              className="p-1 rounded-lg text-ink-muted hover:text-ink hover:bg-canvas transition-colors"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
          <input
            type="text"
            value={impactTitle}
            onChange={(e) => setImpactTitle(e.target.value)}
            placeholder="Tiêu đề nguồn thay đổi (VD: Điều chỉnh hạn mức công tác phí 2027)"
            className="w-full px-3.5 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
          />
          <textarea
            rows={3}
            value={impactText}
            onChange={(e) => setImpactText(e.target.value)}
            placeholder="Dán nội dung quy định/biên bản họp mới để AI đối chiếu với các tài liệu hiện hành..."
            className="w-full px-3.5 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
          />
          <div className="flex justify-end gap-2">
            <button
              type="submit"
              disabled={impactScanning || !impactText.trim()}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-brand text-white text-xs font-semibold hover:bg-brand-hover disabled:opacity-50"
            >
              {impactScanning ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Sparkles className="w-3.5 h-3.5" />}
              <span>Phân tích mâu thuẫn</span>
            </button>
          </div>
        </form>
      )}

      {/* Tabs trạng thái */}
      <div className="flex flex-wrap items-center gap-2">
        {STATUS_TABS.map((tab) => (
          <button
            key={tab.value}
            type="button"
            onClick={() => setStatusFilter(tab.value)}
            className={`px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
              statusFilter === tab.value
                ? "bg-brand-soft text-brand border border-brand/30"
                : "bg-canvas border border-line text-ink-muted hover:text-ink"
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      <SuccessBanner message={notice} onDismiss={() => setNotice(null)} />

      {rolledBackDocId && (
        <div className="rounded-xl border border-ai/30 bg-ai-soft/40 px-4 py-2.5 text-xs text-ink flex items-center justify-between gap-3">
          <span>Bạn có thể xem phiên bản vừa khôi phục và đối chiếu Diff trong lịch sử phiên bản.</span>
          <Link
            to={`/documents/${rolledBackDocId}?tab=versions`}
            state={{ fromTriage: true }}
            className="inline-flex items-center gap-1 font-semibold text-ai hover:underline shrink-0"
          >
            <span>Xem lịch sử phiên bản</span>
            <ExternalLink className="w-3.5 h-3.5" />
          </Link>
        </div>
      )}

      {error !== null && <ErrorBanner error={error} onDismiss={() => setError(null)} />}

      {loading ? (
        <LoadingState message="Đang tải danh sách đề xuất thay đổi..." />
      ) : proposals.length === 0 ? (
        <EmptyState
          title="Không có đề xuất nào ở trạng thái này"
          description="Khi có thay đổi mới mâu thuẫn với tài liệu hiện hành hoặc được quét từ nguồn thay đổi, đề xuất sẽ xuất hiện tại đây."
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
          {/* Cột trái: Danh sách Proposal */}
          <div className="lg:col-span-5 space-y-2.5">
            {proposals.map((item) => {
              const isSelected = selectedProposal?.id === item.id;
              const isChecked = checkedIds.includes(item.id);
              return (
                <div
                  key={item.id}
                  className={`rounded-2xl border p-3.5 transition-all cursor-pointer ${
                    isSelected
                      ? "border-brand bg-brand-soft/30 shadow-sm"
                      : "border-line bg-canvas hover:border-brand/40"
                  }`}
                  onClick={() => setSelectedId(item.id)}
                >
                  <div className="flex items-start gap-2.5">
                    {canApprove && item.status === "PENDING" && (
                      <input
                        type="checkbox"
                        checked={isChecked}
                        onClick={(e) => e.stopPropagation()}
                        onChange={() => toggleChecked(item.id)}
                        aria-label={`Chọn đề xuất ${item.documentTitle}`}
                        className="mt-1 rounded border-line text-brand focus:ring-brand"
                      />
                    )}
                    <div className="flex-1 min-w-0 space-y-1.5">
                      <div className="flex items-start justify-between gap-2">
                        <h3 className="text-sm font-semibold text-ink truncate">{item.documentTitle}</h3>
                        <StatusBadge
                          variant={
                            item.status === "APPROVED"
                              ? "success"
                              : item.status === "PENDING"
                                ? "warning"
                                : "neutral"
                          }
                        >
                          {item.status}
                        </StatusBadge>
                      </div>
                      <div className="text-xs font-medium text-brand">
                        {PROPOSAL_TYPE_LABELS[item.proposalType]}
                      </div>
                      <p className="text-xs text-ink-muted line-clamp-2">{item.reason}</p>
                      <div className="text-[11px] text-ink-muted">
                        Tạo lúc {formatDateTimeVn(item.createdAt)}
                      </div>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Cột phải: Chi tiết Diff & Hành động duyệt */}
          {selectedProposal && (
            <div className="lg:col-span-7 rounded-2xl border border-line bg-canvas p-5 space-y-4 shadow-sm">
              <div className="flex flex-wrap items-start justify-between gap-3 pb-3 border-b border-line">
                <div>
                  <h2 className="text-base font-bold text-ink">{selectedProposal.documentTitle}</h2>
                  <p className="text-xs text-ink-muted mt-1">{selectedProposal.reason}</p>
                </div>
                <Link
                  to={`/documents/${selectedProposal.documentId}`}
                  state={{ fromTriage: true }}
                  className="inline-flex items-center gap-1 text-xs font-medium text-brand hover:underline"
                >
                  <span>Xem tài liệu gốc</span>
                  <ExternalLink className="w-3.5 h-3.5" />
                </Link>
              </div>

              {/* Cảnh báo nền cũ STALE */}
              {selectedProposal.status === "STALE" && (
                <div className="p-3.5 rounded-xl bg-amber-50 border border-amber-200 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                  <div className="flex items-start gap-2 text-xs text-amber-900">
                    <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5 text-amber-700" />
                    <span>
                      Tài liệu gốc đã được cập nhật sang phiên bản mới kể từ khi đề xuất này được tạo. Không thể phê duyệt trực tiếp trên nền cũ.
                    </span>
                  </div>
                  {canApprove && (
                    <button
                      type="button"
                      onClick={() => void handleRecheck()}
                      disabled={submitting}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-amber-700 text-white text-xs font-semibold hover:bg-amber-800 shrink-0"
                    >
                      <RefreshCw className="w-3.5 h-3.5" />
                      <span>Tái đối chiếu</span>
                    </button>
                  )}
                </div>
              )}

              {/* Diff Trước / Sau */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                <div className="rounded-xl border border-rose-200 bg-rose-50/50 p-3 space-y-1.5">
                  <div className="text-xs font-semibold text-rose-800">Nội dung hiện tại (Trước)</div>
                  <pre className="text-xs text-ink whitespace-pre-wrap font-sans leading-relaxed">
                    {selectedProposal.diffBefore || "(Không có đoạn gốc cụ thể)"}
                  </pre>
                </div>
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/50 p-3 space-y-1.5">
                  <div className="text-xs font-semibold text-emerald-800">Đề xuất cập nhật (Sau)</div>
                  <pre className="text-xs text-ink whitespace-pre-wrap font-sans leading-relaxed">
                    {selectedProposal.diffAfter || "(Chưa có nội dung đề xuất)"}
                  </pre>
                </div>
              </div>

              {/* Hành động cho PENDING */}
              {canApprove && selectedProposal.status === "PENDING" && (
                <div className="pt-2 border-t border-line space-y-3">
                  <label className="inline-flex items-center gap-2 text-xs font-medium text-ink cursor-pointer">
                    <input
                      type="checkbox"
                      checked={useEditedContent}
                      onChange={(e) => setUseEditedContent(e.target.checked)}
                      className="rounded border-line text-brand focus:ring-brand"
                    />
                    <span>Chỉnh sửa nội dung trước khi phê duyệt</span>
                  </label>

                  {useEditedContent && (
                    <textarea
                      rows={4}
                      value={editedContent}
                      onChange={(e) => setEditedContent(e.target.value)}
                      className="w-full px-3.5 py-2 rounded-xl bg-sidebar/50 border border-line text-sm text-ink focus:outline-none focus:border-brand"
                    />
                  )}

                  <input
                    type="text"
                    value={reviewNote}
                    onChange={(e) => setReviewNote(e.target.value)}
                    placeholder="Ghi chú phê duyệt (tùy chọn)..."
                    className="w-full px-3.5 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
                  />

                  <div className="flex flex-wrap items-center gap-2.5">
                    <button
                      type="button"
                      onClick={() => void handleApprove()}
                      disabled={submitting}
                      className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-ai text-white text-xs font-semibold hover:opacity-95 disabled:opacity-50"
                    >
                      {submitting ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <CheckCircle2 className="w-3.5 h-3.5" />}
                      <span>Phê duyệt &amp; Xuất bản</span>
                    </button>
                  </div>

                  {/* Từ chối */}
                  <div className="pt-2 border-t border-line/70 flex flex-col sm:flex-row gap-2">
                    <input
                      type="text"
                      value={rejectReason}
                      onChange={(e) => setRejectReason(e.target.value)}
                      placeholder="Nhập lý do từ chối (tối thiểu 10 ký tự)..."
                      className="flex-1 px-3.5 py-2 rounded-xl bg-canvas border border-line text-xs text-ink focus:outline-none focus:border-rose-400"
                    />
                    <button
                      type="button"
                      onClick={() => void handleReject()}
                      disabled={submitting}
                      className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-rose-300 text-rose-700 bg-rose-50 text-xs font-semibold hover:bg-rose-100 disabled:opacity-50 shrink-0"
                    >
                      <XCircle className="w-3.5 h-3.5" />
                      <span>Từ chối</span>
                    </button>
                  </div>
                </div>
              )}

              {/* 1-Click Rollback cho APPROVED */}
              {canApprove && selectedProposal.status === "APPROVED" && (
                <div className="pt-3 border-t border-line flex items-center justify-between gap-3">
                  <span className="text-xs text-ink-muted flex items-center gap-1.5">
                    <AlertTriangle className="w-3.5 h-3.5 text-amber-600" />
                    <span>Nếu duyệt nhầm, bạn có thể hoàn tác về phiên bản trước đó.</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => void handleOneClickRollback()}
                    disabled={submitting}
                    className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl border border-line bg-sidebar text-xs font-semibold text-ink hover:border-brand/40"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    <span>Hoàn tác 1 chạm</span>
                  </button>
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
