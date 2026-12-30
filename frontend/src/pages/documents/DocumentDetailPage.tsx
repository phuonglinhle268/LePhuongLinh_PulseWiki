/**
 * Trang Đọc, Soạn thảo, Lịch sử Phiên bản (CURRENT/SUPERSEDED) & Diff tài liệu Wiki (/documents/:id) — KAN-51.
 * Toàn bộ nội dung Markdown/HTML đều được làm sạch qua DOMPurify trước khi hiển thị.
 */

import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { Link, useLocation, useNavigate, useParams, useSearchParams } from "react-router-dom";
import {
  Archive,
  ArrowLeft,
  CheckCircle2,
  Download,
  Edit3,
  Flag,
  GitCompare,
  History,
  RefreshCw,
  RotateCcw,
  Save,
  ShieldAlert,
  ShieldCheck,
  Trash2,
  Upload,
  X,
} from "lucide-react";
import {
  archiveDocument,
  createNewDocumentVersion,
  downloadDocumentFile,
  flagDocument,
  getDocumentDetail,
  listDocumentVersions,
  restoreDocument,
  retryDocumentIndex,
  rollbackDocumentVersion,
  softDeleteDocument,
  updateDocument,
  verifyDocument,
} from "../../api/document.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type {
  DocType,
  DocumentDetail,
  DocumentVersionItem,
  FlagType,
  SecurityLevel,
} from "../../types/document.types";
import { formatDateTimeVn } from "../../utils/format";
import { computeLineDiff, renderSafeMarkdownHtml } from "../../utils/markdown";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { SuccessBanner } from "../../components/common/SuccessBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";
import { DocumentAclModal } from "../../components/documents/DocumentAclModal";

const VERSION_BADGE_MAP = {
  CURRENT: <StatusBadge variant="success">Hiện hành (CURRENT)</StatusBadge>,
  SUPERSEDED: <StatusBadge variant="neutral">Đã thay thế (SUPERSEDED)</StatusBadge>,
  DRAFT: <StatusBadge variant="warning">Bản nháp (DRAFT)</StatusBadge>,
};

export function DocumentDetailPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const originState =
    (location.state as { fromRag?: boolean; fromTriage?: boolean; sessionId?: string } | null) ?? null;
  const { user, departments } = useAuth();

  const [doc, setDoc] = useState<DocumentDetail | null>(null);
  const [versions, setVersions] = useState<DocumentVersionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionNotice, setActionNotice] = useState<string | null>(null);

  // Chế độ xem / chỉnh sửa
  const initialTab = searchParams.get("tab");
  const [activeTab, setActiveTab] = useState<"read" | "versions" | "diff">(
    initialTab === "versions" || initialTab === "diff" ? initialTab : "read"
  );
  const [editing, setEditing] = useState(false);
  const [editTitle, setEditTitle] = useState("");
  const [editDocType, setEditDocType] = useState<DocType>("SOP");
  const [editSecurity, setEditSecurity] = useState<SecurityLevel>("DEPARTMENT");
  const [editAiIndexable, setEditAiIndexable] = useState(true);
  const [editContent, setEditContent] = useState("");
  const [saveAsNewVersion, setSaveAsNewVersion] = useState(false);
  const [changeNote, setChangeNote] = useState("");
  const [publishNewVersion, setPublishNewVersion] = useState(true);
  const [saving, setSaving] = useState(false);
  const [editFieldErrors, setEditFieldErrors] = useState<{
    title?: string;
    content?: string;
    changeNote?: string;
  }>({});

  // So sánh Diff 2 phiên bản
  const [leftVersionId, setLeftVersionId] = useState("");
  const [rightVersionId, setRightVersionId] = useState("");

  // Modal gắn cờ báo lỗi
  const [flagOpen, setFlagOpen] = useState(false);
  const [flagType, setFlagType] = useState<FlagType>("OUTDATED");
  const [flagReason, setFlagReason] = useState("");
  const [submittingFlag, setSubmittingFlag] = useState(false);
  const [flagReasonError, setFlagReasonError] = useState<string | null>(null);
  const [flagDiscardConfirmOpen, setFlagDiscardConfirmOpen] = useState(false);
  const [aclOpen, setAclOpen] = useState(false);

  const [retryingIndex, setRetryingIndex] = useState(false);

  const canEdit = user?.role !== "VIEWER";
  const isOwnerOrAdmin = user?.role === "COMPANY_ADMIN" || user?.role === "DOC_OWNER";

  const loadData = useCallback(async () => {
    if (!id) return;
    setLoading(true);
    setError(null);
    try {
      const [detail, versionList] = await Promise.all([
        getDocumentDetail(id),
        listDocumentVersions(id),
      ]);
      setDoc(detail);
      setVersions(versionList);
      setEditTitle(detail.title);
      setEditDocType(detail.docType);
      setEditSecurity(detail.securityLevel);
      setEditAiIndexable(detail.aiIndexable);
      setEditContent(detail.contentMarkdown);

      if (versionList.length >= 2) {
        setRightVersionId(versionList[0].id);
        setLeftVersionId(versionList[1].id);
      } else if (versionList.length === 1) {
        setRightVersionId(versionList[0].id);
        setLeftVersionId(versionList[0].id);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể tải chi tiết tài liệu.");
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const safeHtml = useMemo(
    () => renderSafeMarkdownHtml(doc?.contentMarkdown ?? ""),
    [doc?.contentMarkdown]
  );

  const safePreviewHtml = useMemo(
    () => renderSafeMarkdownHtml(editContent),
    [editContent]
  );

  const diffLines = useMemo(() => {
    const left = versions.find((v) => v.id === leftVersionId)?.contentMarkdown ?? "";
    const right = versions.find((v) => v.id === rightVersionId)?.contentMarkdown ?? "";
    return computeLineDiff(left, right);
  }, [versions, leftVersionId, rightVersionId]);

  async function handleSaveEdit(event: FormEvent) {
    event.preventDefault();
    if (!doc) return;
    setError(null);
    setActionNotice(null);

    const nextErrors: typeof editFieldErrors = {};

    if (saveAsNewVersion) {
      if (!editContent.trim()) {
        nextErrors.content = "Nội dung phiên bản mới không được để trống.";
      }
      if (changeNote.trim().length > 500) {
        nextErrors.changeNote = "Ghi chú thay đổi tối đa 500 ký tự.";
      }
    } else {
      if (!editTitle.trim()) {
        nextErrors.title = "Tiêu đề tài liệu không được để trống.";
      } else if (editTitle.trim().length > 255) {
        nextErrors.title = "Tiêu đề tài liệu tối đa 255 ký tự.";
      }
      if (!editContent.trim()) {
        nextErrors.content = "Nội dung tài liệu không được để trống.";
      }
    }

    if (Object.keys(nextErrors).length > 0) {
      setEditFieldErrors(nextErrors);
      return;
    }
    setEditFieldErrors({});

    setSaving(true);

    try {
      if (saveAsNewVersion) {
        await createNewDocumentVersion(doc.id, {
          contentMarkdown: editContent,
          lockVersion: doc.lockVersion,
          changeNote: changeNote.trim() || undefined,
          publish: isOwnerOrAdmin ? publishNewVersion : false,
        });
        setActionNotice("Đã phát hành phiên bản mới thành công.");
      } else {
        await updateDocument(doc.id, {
          title: editTitle.trim(),
          docType: editDocType,
          securityLevel: editSecurity,
          aiIndexable: editAiIndexable,
          contentMarkdown: editContent,
          lockVersion: doc.lockVersion,
          tags: doc.tags,
        });
        setActionNotice("Đã lưu thay đổi tài liệu thành công.");
      }
      setEditing(false);
      await loadData();
    } catch (err) {
      if (err instanceof ApiError && err.error === "DOC_LOCK_CONFLICT") {
        setError(
          "Tài liệu vừa được người khác cập nhật trước đó. Vui lòng tải lại dữ liệu mới nhất trước khi lưu."
        );
      } else {
        setError(err instanceof Error ? err.message : "Không thể lưu thay đổi.");
      }
    } finally {
      setSaving(false);
    }
  }

  async function handleVerify() {
    if (!doc) return;
    setError(null);
    try {
      await verifyDocument(doc.id);
      setActionNotice("Đã xác thực và xuất bản tài liệu chính thức.");
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể xuất bản tài liệu.");
    }
  }

  async function handleRetryIndex() {
    if (!doc) return;
    setError(null);
    setRetryingIndex(true);
    try {
      const res = await retryDocumentIndex(doc.id);
      setActionNotice(res.message);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể chạy lại lập chỉ mục AI.");
    } finally {
      setRetryingIndex(false);
    }
  }

  async function handleRollback(versionId: string, label: string) {
    if (!doc) return;
    setError(null);
    try {
      await rollbackDocumentVersion(doc.id, versionId, doc.lockVersion);
      setActionNotice(`Đã khôi phục nội dung từ phiên bản ${label} thành phiên bản hiện hành mới.`);
      setActiveTab("read");
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể khôi phục phiên bản.");
    }
  }

  async function handleArchiveOrRestore() {
    if (!doc) return;
    setError(null);
    try {
      if (doc.status === "ARCHIVED") {
        await restoreDocument(doc.id);
        setActionNotice("Đã khôi phục tài liệu từ trạng thái lưu trữ.");
      } else {
        await archiveDocument(doc.id);
        setActionNotice("Đã chuyển tài liệu vào trạng thái lưu trữ.");
      }
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể cập nhật trạng thái lưu trữ.");
    }
  }

  async function handleDelete() {
    if (!doc || !window.confirm("Bạn chắc chắn muốn xóa tài liệu này khỏi kho hoạt động?")) {
      return;
    }
    setError(null);
    try {
      await softDeleteDocument(doc.id);
      navigate("/documents");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể xóa tài liệu.");
    }
  }

  function handleRequestCloseFlag() {
    if (submittingFlag) return;
    if (flagReason.trim().length > 0) {
      setFlagDiscardConfirmOpen(true);
      return;
    }
    setFlagOpen(false);
  }

  function handleConfirmDiscardFlag() {
    setFlagDiscardConfirmOpen(false);
    setFlagOpen(false);
    setFlagReason("");
    setFlagReasonError(null);
  }

  useEffect(() => {
    if (!flagOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      if (flagDiscardConfirmOpen) {
        setFlagDiscardConfirmOpen(false);
      } else if (!submittingFlag) {
        if (flagReason.trim().length > 0) {
          setFlagDiscardConfirmOpen(true);
        } else {
          setFlagOpen(false);
        }
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [flagOpen, flagDiscardConfirmOpen, flagReason, submittingFlag]);

  async function handleSubmitFlag(event: FormEvent) {
    event.preventDefault();
    if (!doc) return;
    if (!flagReason.trim()) {
      setFlagReasonError("Vui lòng nhập chi tiết cần rà soát.");
      return;
    }
    setFlagReasonError(null);
    setSubmittingFlag(true);
    setError(null);
    try {
      const res = await flagDocument(doc.id, {
        flagType,
        reason: flagReason.trim(),
      });
      setActionNotice(res.message);
      setFlagDiscardConfirmOpen(false);
      setFlagOpen(false);
      setFlagReason("");
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể gửi báo cáo lỗi.");
    } finally {
      setSubmittingFlag(false);
    }
  }

  if (loading) {
    return <LoadingState message="Đang tải nội dung tài liệu..." />;
  }

  if (!doc) {
    return (
      <div className="space-y-4">
        <ErrorBanner error={error ?? "Không thể tải chi tiết tài liệu."} />
        <Link to="/documents" className="inline-flex items-center gap-2 text-sm text-brand hover:underline">
          <ArrowLeft className="w-4 h-4" />
          <span>Quay lại Kho Wiki</span>
        </Link>
      </div>
    );
  }

  const deptName = departments.find((d) => d.id === doc.departmentId)?.name ?? "Phòng ban";

  return (
    <div className="space-y-6 animate-fade-up">
      {/* Thanh điều hướng trên */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          {originState?.fromRag ? (
            <Link
              to="/rag"
              state={{ sessionId: originState.sessionId }}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-ai-soft text-ai text-xs font-semibold hover:bg-ai/15 transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Quay lại Hỏi đáp AI</span>
            </Link>
          ) : originState?.fromTriage ? (
            <Link
              to="/triage"
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-brand-soft text-brand text-xs font-semibold hover:bg-brand/15 transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Quay lại Duyệt đề xuất</span>
            </Link>
          ) : (
            <button
              type="button"
              onClick={() => navigate(-1)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-sidebar border border-line text-ink text-xs font-semibold hover:border-brand/40 transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              <span>Quay lại trang trước</span>
            </button>
          )}
          <Link
            to="/documents"
            className="inline-flex items-center gap-1.5 text-sm text-ink-muted hover:text-brand transition-colors"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Kho Wiki nội bộ</span>
          </Link>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {doc.fileStorageKey && (
            <button
              type="button"
              onClick={() => void downloadDocumentFile(doc.id, undefined, `${doc.title}.bin`)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink"
            >
              <Download className="w-3.5 h-3.5" />
              <span>Tải tệp gốc</span>
            </button>
          )}

          <button
            type="button"
            onClick={() => setFlagOpen(true)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-amber-200 bg-amber-50/70 hover:bg-amber-50 text-xs font-medium text-amber-800"
          >
            <Flag className="w-3.5 h-3.5" />
            <span>Báo lỗi / Hết hạn</span>
          </button>

          {isOwnerOrAdmin && (
            <button
              type="button"
              onClick={() => setAclOpen(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink"
            >
              <ShieldCheck className="w-3.5 h-3.5 text-brand" />
              <span>Chia sẻ (ACL)</span>
              {doc.aclEntries.length > 0 && (
                <span className="px-1.5 py-0.2 rounded-md bg-brand-soft text-brand text-[10px] font-bold">
                  {doc.aclEntries.length}
                </span>
              )}
            </button>
          )}

          {canEdit && (
            <Link
              to={`/idp/upload?targetDocumentId=${doc.id}&departmentId=${doc.departmentId}&lockVersion=${doc.lockVersion}&title=${encodeURIComponent(doc.title)}`}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-ai/40 bg-ai-soft/60 hover:bg-ai-soft text-xs font-semibold text-ai"
            >
              <Upload className="w-3.5 h-3.5" />
              <span>Tải tệp bản mới</span>
            </Link>
          )}

          {canEdit && doc.status !== "ARCHIVED" && (
            <button
              type="button"
              onClick={() => {
                setEditing((prev) => !prev);
                setActiveTab("read");
              }}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs font-semibold"
            >
              <Edit3 className="w-3.5 h-3.5" />
              <span>{editing ? "Đóng soạn thảo" : "Chỉnh sửa"}</span>
            </button>
          )}
        </div>
      </div>

      {error && <ErrorBanner error={error} onDismiss={() => setError(null)} />}
      <SuccessBanner message={actionNotice} onDismiss={() => setActionNotice(null)} />

      {/* Tiêu đề & Metadata chính */}
      <div className="rounded-2xl border border-line bg-canvas p-6 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-start lg:justify-between gap-4">
          <div className="space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <span className="px-2.5 py-0.5 rounded-lg bg-sidebar border border-line font-mono text-xs font-semibold text-ink">
                {doc.versionLabel}
              </span>
              {VERSION_BADGE_MAP[doc.versionStatus]}
              {doc.indexStatus === "INDEXED" && <StatusBadge variant="ai">AI đã lập chỉ mục</StatusBadge>}
              {doc.indexStatus === "FAILED" && <StatusBadge variant="danger">Lỗi lập chỉ mục AI</StatusBadge>}
              {doc.indexStatus === "PENDING" && <StatusBadge variant="warning">Đang lập chỉ mục AI</StatusBadge>}
            </div>
            <h1 className="text-2xl font-bold text-ink">{doc.title}</h1>
            <div className="flex flex-wrap items-center gap-3 text-xs text-ink-muted">
              <span>Phòng ban: <strong className="text-ink">{deptName}</strong></span>
              {doc.docType === "OTHER" &&
                doc.tags?.find((t) => t.startsWith("LOAI:")) && (
                  <>
                    <span>•</span>
                    <span>
                      Loại:{" "}
                      <strong className="text-ink">
                        {doc.tags.find((t) => t.startsWith("LOAI:"))!.slice(5)}
                      </strong>
                    </span>
                  </>
                )}
              <span>•</span>
              <span>Cập nhật: {formatDateTimeVn(doc.updatedAt)}</span>
              <span>•</span>
              <span>Chu kỳ rà soát: {doc.reviewCycleDays} ngày</span>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2 shrink-0">
            {(doc.indexStatus === "FAILED" || doc.indexStatus === "PENDING") && canEdit && (
              <button
                type="button"
                disabled={retryingIndex}
                onClick={handleRetryIndex}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-brand/40 bg-brand-soft/60 text-brand hover:bg-brand-soft text-xs font-semibold"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${retryingIndex ? "animate-spin" : ""}`} />
                <span>{retryingIndex ? "Đang thử lại..." : "Thử lại chỉ mục AI"}</span>
              </button>
            )}

            {isOwnerOrAdmin && doc.status === "DRAFT" && (
              <button
                type="button"
                onClick={handleVerify}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold"
              >
                <CheckCircle2 className="w-3.5 h-3.5" />
                <span>Xuất bản chính thức</span>
              </button>
            )}

            {isOwnerOrAdmin && (
              <>
                <button
                  type="button"
                  onClick={handleArchiveOrRestore}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line text-xs font-medium text-ink-muted hover:text-ink"
                >
                  <Archive className="w-3.5 h-3.5" />
                  <span>{doc.status === "ARCHIVED" ? "Khôi phục" : "Lưu trữ"}</span>
                </button>
                <button
                  type="button"
                  onClick={handleDelete}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-red-200 text-xs font-medium text-red-600 hover:bg-red-50"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                  <span>Xóa</span>
                </button>
              </>
            )}
          </div>
        </div>

        {/* Cảnh báo PII phát hiện nếu có */}
        {doc.piiFlags.length > 0 && (
          <div className="rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3 text-xs text-amber-900 flex items-start gap-2.5">
            <ShieldAlert className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" />
            <div>
              <strong>Phát hiện {doc.piiFlags.length} dấu hiệu dữ liệu nhạy cảm:</strong>{" "}
              {doc.piiFlags.map((f) => `${f.type} (dòng ${f.lineNumbers.join(", ")})`).join(", ")}.
            </div>
          </div>
        )}

        {/* Thanh chuyển Tab Nội dung / Lịch sử phiên bản / So sánh Diff */}
        <div className="flex items-center gap-2 border-t border-line pt-4">
          <button
            type="button"
            onClick={() => setActiveTab("read")}
            className={`px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
              activeTab === "read"
                ? "bg-brand-soft text-brand"
                : "text-ink-muted hover:bg-sidebar"
            }`}
          >
            Nội dung tài liệu
          </button>
          <button
            type="button"
            onClick={() => {
              setEditing(false);
              setActiveTab("versions");
            }}
            className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
              activeTab === "versions"
                ? "bg-brand-soft text-brand"
                : "text-ink-muted hover:bg-sidebar"
            }`}
          >
            <History className="w-3.5 h-3.5" />
            <span>Lịch sử phiên bản ({versions.length})</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setEditing(false);
              setActiveTab("diff");
            }}
            className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold transition-colors ${
              activeTab === "diff"
                ? "bg-brand-soft text-brand"
                : "text-ink-muted hover:bg-sidebar"
            }`}
          >
            <GitCompare className="w-3.5 h-3.5" />
            <span>So sánh thay đổi (Diff)</span>
          </button>
        </div>
      </div>

      {/* Tab 1: Đọc hoặc Soạn thảo Split-View */}
      {activeTab === "read" && !editing && (
        <article
          className="rounded-2xl border border-line bg-canvas p-6 sm:p-8 prose max-w-none"
          dangerouslySetInnerHTML={{ __html: safeHtml }}
        />
      )}

      {activeTab === "read" && editing && (
        <form onSubmit={handleSaveEdit} className="rounded-2xl border border-line bg-canvas p-6 space-y-5">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div className="sm:col-span-2">
              <label className="block text-xs font-semibold text-ink mb-1.5">
                Tiêu đề {!saveAsNewVersion && <span className="text-red-500">*</span>}
              </label>
              <input
                type="text"
                value={editTitle}
                onChange={(e) => {
                  setEditTitle(e.target.value);
                  if (editFieldErrors.title) {
                    setEditFieldErrors((prev) => ({ ...prev, title: undefined }));
                  }
                }}
                disabled={saveAsNewVersion}
                className={`w-full px-3.5 py-2 rounded-xl border text-sm disabled:bg-sidebar focus:outline-none ${
                  editFieldErrors.title
                    ? "border-red-400 focus:border-red-500"
                    : "border-line focus:border-brand"
                }`}
              />
              {editFieldErrors.title && (
                <p className="mt-1 text-xs text-red-600">{editFieldErrors.title}</p>
              )}
            </div>
            <div>
              <label className="block text-xs font-semibold text-ink mb-1.5">
                Phạm vi {!saveAsNewVersion && <span className="text-red-500">*</span>}
              </label>
              <select
                value={editSecurity}
                onChange={(e) => setEditSecurity(e.target.value as SecurityLevel)}
                disabled={saveAsNewVersion}
                className="w-full px-3 py-2 rounded-xl border border-line text-sm disabled:bg-sidebar"
              >
                <option value="PUBLIC_ORG">Toàn công ty</option>
                <option value="DEPARTMENT">Phòng ban</option>
                <option value="RESTRICTED">Hạn chế</option>
              </select>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-semibold text-ink mb-1.5">
                Trình soạn thảo Markdown <span className="text-red-500">*</span>
              </label>
              <textarea
                rows={14}
                value={editContent}
                onChange={(e) => {
                  setEditContent(e.target.value);
                  if (editFieldErrors.content) {
                    setEditFieldErrors((prev) => ({ ...prev, content: undefined }));
                  }
                }}
                className={`w-full p-4 rounded-xl border font-mono text-sm focus:outline-none ${
                  editFieldErrors.content
                    ? "border-red-400 focus:border-red-500"
                    : "border-line focus:border-brand"
                }`}
              />
              {editFieldErrors.content && (
                <p className="mt-1 text-xs text-red-600">{editFieldErrors.content}</p>
              )}
            </div>
            <div>
              <div className="text-xs font-semibold text-ink mb-1.5">
                Xem trước an toàn
              </div>
              <div
                className="h-[346px] overflow-y-auto p-4 rounded-xl border border-line bg-sidebar/40"
                dangerouslySetInnerHTML={{ __html: safePreviewHtml }}
              />
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-5 text-xs text-ink border-t border-line pt-4">
            <label className="inline-flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={saveAsNewVersion}
                onChange={(e) => setSaveAsNewVersion(e.target.checked)}
              />
              <span>Phát hành thành phiên bản mới (giữ lại phiên bản cũ)</span>
            </label>

            {saveAsNewVersion && isOwnerOrAdmin && (
              <label className="inline-flex items-center gap-2 cursor-pointer">
                <input
                  type="checkbox"
                  checked={publishNewVersion}
                  onChange={(e) => setPublishNewVersion(e.target.checked)}
                />
                <span>Xuất bản bản mới thành Hiện hành (CURRENT)</span>
              </label>
            )}
          </div>

          {saveAsNewVersion && (
            <div>
              <input
                type="text"
                value={changeNote}
                onChange={(e) => {
                  setChangeNote(e.target.value);
                  if (editFieldErrors.changeNote) {
                    setEditFieldErrors((prev) => ({ ...prev, changeNote: undefined }));
                  }
                }}
                placeholder="Ghi chú thay đổi (ví dụ: Cập nhật định mức phụ cấp mới)..."
                className={`w-full px-3.5 py-2 rounded-xl border text-sm focus:outline-none ${
                  editFieldErrors.changeNote
                    ? "border-red-400 focus:border-red-500"
                    : "border-line focus:border-brand"
                }`}
              />
              {editFieldErrors.changeNote && (
                <p className="mt-1 text-xs text-red-600">{editFieldErrors.changeNote}</p>
              )}
            </div>
          )}

          <div className="flex justify-end gap-2.5">
            <button
              type="button"
              onClick={() => setEditing(false)}
              className="px-4 py-2 rounded-xl border border-line text-sm text-ink-muted hover:text-ink"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 px-5 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold disabled:opacity-50"
            >
              <Save className="w-4 h-4" />
              <span>{saving ? "Đang lưu..." : "Lưu thay đổi"}</span>
            </button>
          </div>
        </form>
      )}

      {/* Tab 2: Lịch sử phiên bản */}
      {activeTab === "versions" && (
        <div className="rounded-2xl border border-line bg-canvas divide-y divide-line">
          {versions.map((ver) => (
            <div key={ver.id} className="p-5 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-mono font-bold text-sm text-ink">{ver.versionLabel}</span>
                  {VERSION_BADGE_MAP[ver.versionStatus]}
                </div>
                <p className="text-xs text-ink-muted">
                  {ver.changeNote ?? "Không có ghi chú"} • {formatDateTimeVn(ver.createdAt)}
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                {ver.fileStorageKey && (
                  <button
                    type="button"
                    onClick={() =>
                      void downloadDocumentFile(doc.id, ver.id, `${doc.title}-${ver.versionLabel}.bin`)
                    }
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-line text-xs font-medium text-ink hover:bg-sidebar"
                  >
                    <Download className="w-3.5 h-3.5" />
                    <span>Tải bản {ver.versionLabel}</span>
                  </button>
                )}

                {isOwnerOrAdmin && ver.versionStatus === "SUPERSEDED" && (
                  <button
                    type="button"
                    onClick={() => void handleRollback(ver.id, ver.versionLabel)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-brand/40 text-xs font-semibold text-brand hover:bg-brand-soft"
                  >
                    <RotateCcw className="w-3.5 h-3.5" />
                    <span>Khôi phục bản này</span>
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Tab 3: So sánh Diff giữa 2 phiên bản */}
      {activeTab === "diff" && (
        <div className="rounded-2xl border border-line bg-canvas p-6 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-semibold text-ink mb-1">Phiên bản gốc (Cũ)</label>
              <select
                value={leftVersionId}
                onChange={(e) => setLeftVersionId(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-line text-sm"
              >
                {versions.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.versionLabel} ({v.versionStatus})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-ink mb-1">Phiên bản đối chiếu (Mới)</label>
              <select
                value={rightVersionId}
                onChange={(e) => setRightVersionId(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-line text-sm"
              >
                {versions.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.versionLabel} ({v.versionStatus})
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="rounded-xl border border-line overflow-hidden font-mono text-xs">
            {diffLines.map((line, idx) => (
              <div
                key={idx}
                className={`px-4 py-1.5 whitespace-pre-wrap border-b border-line/40 last:border-b-0 ${
                  line.type === "added"
                    ? "bg-emerald-50 text-emerald-900"
                    : line.type === "removed"
                    ? "bg-red-50 text-red-900 line-through"
                    : "bg-canvas text-ink-muted"
                }`}
              >
                <span className="inline-block w-5 select-none font-bold">
                  {line.type === "added" ? "+" : line.type === "removed" ? "-" : " "}
                </span>
                {line.text || " "}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Modal Gắn cờ báo lỗi (Portal toàn màn hình, luôn căn giữa viewport) */}
      {flagOpen &&
        createPortal(
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="flag-modal-title"
            onClick={(e) => {
              if (e.target === e.currentTarget) {
                handleRequestCloseFlag();
              }
            }}
            className="fixed inset-0 z-[100] bg-ink/50 backdrop-blur-[2px] flex items-center justify-center p-4 sm:p-6"
          >
            <div className="w-full max-w-xl rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden animate-pop-in">
              <div className="px-6 py-4 border-b border-line flex items-center justify-between bg-sidebar/50">
                <span id="flag-modal-title" className="font-semibold text-base text-ink">
                  Báo lỗi hoặc tài liệu hết hạn
                </span>
                <button
                  type="button"
                  onClick={handleRequestCloseFlag}
                  aria-label="Đóng biểu mẫu báo lỗi"
                  className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-sidebar transition-colors"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
              <form onSubmit={handleSubmitFlag} className="p-6 space-y-5">
                <div>
                  <label className="block text-xs font-semibold text-ink mb-1.5">Loại phản ánh</label>
                  <select
                    value={flagType}
                    onChange={(e) => setFlagType(e.target.value as FlagType)}
                    className="w-full px-3.5 py-2.5 rounded-xl border border-line bg-canvas text-sm text-ink focus:outline-none focus:ring-2 focus:ring-brand/25 focus:border-brand"
                  >
                    <option value="OUTDATED">Nội dung đã lỗi thời / hết hạn</option>
                    <option value="CONFLICT">Mâu thuẫn với tài liệu khác</option>
                    <option value="MISSING_INFO">Thiếu thông tin quan trọng</option>
                    <option value="OTHER">Khác</option>
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-semibold text-ink mb-1.5">
                    Chi tiết cần rà soát <span className="text-red-500">*</span>
                  </label>
                  <textarea
                    rows={6}
                    value={flagReason}
                    onChange={(e) => {
                      setFlagReason(e.target.value);
                      if (flagReasonError) setFlagReasonError(null);
                    }}
                    placeholder="Mô tả rõ đoạn nào đang sai hoặc cần cập nhật..."
                    className={`w-full px-3.5 py-2.5 rounded-xl border bg-canvas text-sm text-ink focus:outline-none ${
                      flagReasonError
                        ? "border-red-400 focus:border-red-500"
                        : "border-line focus:ring-2 focus:ring-brand/25 focus:border-brand"
                    }`}
                  />
                  {flagReasonError && (
                    <p className="mt-1 text-xs text-red-600">{flagReasonError}</p>
                  )}
                </div>
                <div className="flex justify-end gap-2.5 pt-1">
                  <button
                    type="button"
                    onClick={handleRequestCloseFlag}
                    className="px-4 py-2.5 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink transition-colors"
                  >
                    Đóng
                  </button>
                  <button
                    type="submit"
                    disabled={submittingFlag}
                    className="px-5 py-2.5 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs font-semibold disabled:opacity-50 transition-colors"
                  >
                    {submittingFlag ? "Đang gửi..." : "Gửi thông báo cho chủ tài liệu"}
                  </button>
                </div>
              </form>
            </div>

            {flagDiscardConfirmOpen && (
              <div
                role="alertdialog"
                aria-modal="true"
                aria-labelledby="flag-discard-title"
                onClick={(e) => {
                  if (e.target === e.currentTarget) {
                    setFlagDiscardConfirmOpen(false);
                  }
                }}
                className="fixed inset-0 z-[110] bg-ink/50 flex items-center justify-center p-4"
              >
                <div className="w-full max-w-md rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden animate-pop-in">
                  <div className="px-5 py-4 border-b border-line bg-sidebar/50">
                    <h3 id="flag-discard-title" className="text-sm font-semibold text-ink">
                      Xác nhận đóng biểu mẫu?
                    </h3>
                  </div>
                  <div className="p-5 space-y-4">
                    <p className="text-sm text-ink-muted leading-relaxed">
                      Nội dung chi tiết cần rà soát bạn đã nhập sẽ bị mất nếu đóng biểu mẫu này.
                    </p>
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => setFlagDiscardConfirmOpen(false)}
                        className="px-4 py-2 rounded-xl border border-line bg-canvas hover:bg-sidebar text-xs font-medium text-ink transition-colors"
                      >
                        Tiếp tục nhập
                      </button>
                      <button
                        type="button"
                        onClick={handleConfirmDiscardFlag}
                        className="px-4 py-2 rounded-xl bg-red-600 hover:bg-red-700 text-white text-xs font-semibold transition-colors"
                      >
                        Bỏ nội dung & Đóng
                      </button>
                    </div>
                  </div>
                </div>
              </div>
            )}
          </div>,
          document.body
        )}

      <DocumentAclModal
        open={aclOpen}
        documentId={doc.id}
        documentTitle={doc.title}
        securityLevel={doc.securityLevel}
        initialEntries={doc.aclEntries}
        departments={departments}
        onClose={() => setAclOpen(false)}
        onSaved={(updatedEntries) => {
          setDoc((prev) => (prev ? { ...prev, aclEntries: updatedEntries } : prev));
          setActionNotice("Đã cập nhật danh sách quyền truy cập (ACL) cho tài liệu.");
        }}
      />
    </div>
  );
}
