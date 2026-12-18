/**
 * Trang Tải lên Tài liệu Thông minh 2 cột (/idp/upload) — KAN-53.
 *
 * - Cột trái: Tải tệp (PDF/DOCX/MD/TXT/PNG/JPG <= 10MB), khai báo nhạy cảm, xem trước Markdown (DOMPurify) & cảnh báo PII cục bộ.
 * - Cột phải: Phát hiện tài liệu cũ kèm link trực tiếp + 2 lựa chọn (Cập nhật phiên bản mới / Tạo tài liệu mới),
 *   Metadata gợi ý từ AI, đánh giá độ sẵn sàng nội dung và nút Xác nhận lưu.
 */

import { useEffect, useMemo, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import {
  AlertTriangle,
  ArrowRight,
  CheckCircle2,
  ExternalLink,
  FileText,
  FileUp,
  Layers,
  RefreshCw,
  ShieldAlert,
  Sparkles,
  Upload,
} from "lucide-react";
import { analyzeIdpUpload, commitIdpUpload } from "../../api/idp.api";
import { retryDocumentIndex } from "../../api/document.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type {
  DocType,
  IdpAnalyzeResponse,
  IdpCommitAction,
  IdpCommitResponse,
  SecurityLevel,
} from "../../types/document.types";
import { renderSafeMarkdownHtml } from "../../utils/markdown";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { StatusBadge } from "../../components/common/StatusBadge";

export function SmartUploadPage() {
  const { user, departments } = useAuth();
  const [searchParams] = useSearchParams();

  const presetTargetDocId = searchParams.get("targetDocumentId") ?? "";
  const presetDeptId = searchParams.get("departmentId") ?? "";
  const presetLockVersion = searchParams.get("lockVersion");
  const presetTitle = searchParams.get("title") ?? "";

  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [departmentId, setDepartmentId] = useState(presetDeptId);
  const [sensitiveDeclared, setSensitiveDeclared] = useState(false);

  const [analyzing, setAnalyzing] = useState(false);
  const [analyzeError, setAnalyzeError] = useState<string | null>(null);
  const [analysis, setAnalysis] = useState<IdpAnalyzeResponse | null>(null);

  // Form bên cột phải (Bước 2: Commit)
  const [action, setAction] = useState<IdpCommitAction>(
    presetTargetDocId ? "UPDATE_VERSION" : "CREATE_NEW"
  );
  const [targetDocumentId, setTargetDocumentId] = useState(presetTargetDocId);
  const [title, setTitle] = useState(presetTitle);
  const [docType, setDocType] = useState<DocType>("SOP");
  const [securityLevel, setSecurityLevel] = useState<SecurityLevel>("DEPARTMENT");
  const [aiIndexable, setAiIndexable] = useState(true);
  const [contentMarkdown, setContentMarkdown] = useState("");
  const [aiSummary, setAiSummary] = useState("");
  const [tagsInput, setTagsInput] = useState("");
  const [changeNote, setChangeNote] = useState("");
  const [publish, setPublish] = useState(false);
  const [previewMode, setPreviewMode] = useState<"edit" | "preview">("preview");

  const [committing, setCommitting] = useState(false);
  const [commitError, setCommitError] = useState<string | null>(null);
  const [commitResult, setCommitResult] = useState<IdpCommitResponse | null>(null);
  const [retrying, setRetrying] = useState(false);

  const isOwnerOrAdmin = user?.role === "COMPANY_ADMIN" || user?.role === "DOC_OWNER";

  useEffect(() => {
    if (!departmentId && departments.length > 0) {
      setDepartmentId(departments[0].id);
    }
  }, [departments, departmentId]);

  const safePreviewHtml = useMemo(
    () => renderSafeMarkdownHtml(contentMarkdown),
    [contentMarkdown]
  );

  // Đánh giá nhanh 4 tiêu chí sẵn sàng trước khi lưu
  const readinessChecks = useMemo(() => {
    const hasTitle = title.trim().length >= 5;
    const hasStructure = /^#{1,3}\s+.+/m.test(contentMarkdown);
    const hasEnoughBody = contentMarkdown.trim().length >= 80;
    const piiSafe = !(analysis?.piiScan.forceRestricted ?? false);
    const score = [hasTitle, hasStructure, hasEnoughBody, piiSafe].filter(Boolean).length;
    return { hasTitle, hasStructure, hasEnoughBody, piiSafe, score };
  }, [title, contentMarkdown, analysis]);

  async function handleAnalyze(event: FormEvent) {
    event.preventDefault();
    if (!selectedFile || !departmentId) {
      setAnalyzeError("Vui lòng chọn phòng ban và tệp cần phân tích.");
      return;
    }
    setAnalyzing(true);
    setAnalyzeError(null);
    setCommitError(null);
    setCommitResult(null);

    try {
      const res = await analyzeIdpUpload(selectedFile, departmentId, sensitiveDeclared);
      setAnalysis(res);
      setContentMarkdown(res.extractedMarkdown);
      setTitle(presetTitle || res.suggestedMetadata.suggestedTitle || selectedFile.name);
      setDocType(res.suggestedMetadata.suggestedDocType);
      setSecurityLevel(
        res.piiScan.forceRestricted ? "RESTRICTED" : res.suggestedMetadata.suggestedSecurityLevel
      );
      setAiIndexable(!res.piiScan.forceRestricted && res.piiScan.aiAllowed);
      setAiSummary(res.suggestedMetadata.suggestedSummary ?? "");
      setTagsInput((res.suggestedMetadata.suggestedTags ?? []).join(", "));

      if (presetTargetDocId) {
        setAction("UPDATE_VERSION");
        setTargetDocumentId(presetTargetDocId);
      } else if (res.matchedDocument) {
        setAction("UPDATE_VERSION");
        setTargetDocumentId(res.matchedDocument.documentId);
      } else {
        setAction("CREATE_NEW");
        setTargetDocumentId("");
      }
      setPublish(isOwnerOrAdmin);
    } catch (err) {
      if (err instanceof ApiError) {
        setAnalyzeError(err.message);
      } else {
        setAnalyzeError("Không thể phân tích tệp tải lên. Vui lòng thử lại.");
      }
    } finally {
      setAnalyzing(false);
    }
  }

  async function handleCommit(event: FormEvent) {
    event.preventDefault();
    if (!analysis) return;

    setCommitting(true);
    setCommitError(null);

    try {
      const tags = tagsInput
        .split(",")
        .map((t) => t.trim())
        .filter(Boolean);

      const res = await commitIdpUpload({
        storageKey: analysis.storageKey,
        action,
        targetDocumentId: action === "UPDATE_VERSION" ? targetDocumentId || null : null,
        expectedLockVersion:
          action === "UPDATE_VERSION" && presetLockVersion
            ? Number(presetLockVersion)
            : null,
        departmentId,
        title: title.trim(),
        docType,
        securityLevel,
        aiIndexable,
        contentMarkdown,
        aiSummary: aiSummary.trim() || null,
        tags,
        changeNote: changeNote.trim() || null,
        publish: isOwnerOrAdmin ? publish : false,
      });
      setCommitResult(res);
    } catch (err) {
      if (err instanceof ApiError) {
        setCommitError(err.message);
      } else {
        setCommitError("Không thể lưu tài liệu. Vui lòng thử lại.");
      }
    } finally {
      setCommitting(false);
    }
  }

  async function handleRetryIndexAfterCommit() {
    if (!commitResult) return;
    setRetrying(true);
    setCommitError(null);
    try {
      const retryRes = await retryDocumentIndex(commitResult.documentId);
      setCommitResult({
        ...commitResult,
        indexStatus: retryRes.indexStatus,
        indexedChunks: retryRes.indexedChunks,
        message: retryRes.message,
      });
    } catch (err) {
      setCommitError(err instanceof Error ? err.message : "Thử lại chỉ mục AI thất bại.");
    } finally {
      setRetrying(false);
    }
  }

  return (
    <div className="space-y-6 animate-fade-up">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-ink tracking-tight flex items-center gap-2.5">
            <Sparkles className="w-6 h-6 text-ai" />
            <span>Tải lên tài liệu thông minh</span>
          </h1>
          <p className="text-sm text-ink-muted mt-1">
            Tự động trích xuất nội dung, kiểm tra dữ liệu nhạy cảm cục bộ và phát hiện tài liệu cũ trước khi lưu.
          </p>
        </div>

        <Link
          to="/documents"
          className="inline-flex items-center gap-1.5 text-sm font-medium text-brand hover:underline"
        >
          <span>Về Kho Wiki nội bộ</span>
          <ArrowRight className="w-4 h-4" />
        </Link>
      </div>

      {/* Bố cục 2 cột chính */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-6 items-start">
        {/* Cột trái (7/12): Tải tệp + Khai báo nhạy cảm + Xem trước & PII */}
        <div className="xl:col-span-7 space-y-5">
          <form
            onSubmit={handleAnalyze}
            className="rounded-2xl border border-line bg-canvas p-6 space-y-4"
          >
            <div className="flex items-center justify-between">
              <h2 className="font-semibold text-ink flex items-center gap-2">
                <Upload className="w-4 h-4 text-brand" />
                <span>Bước 1: Chọn tệp & Phân tích an toàn</span>
              </h2>
              <span className="text-xs text-ink-muted">PDF, DOCX, MD, TXT, PNG, JPG (&le; 10MB)</span>
            </div>

            {analyzeError && <ErrorBanner error={analyzeError} />}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-xs font-semibold text-ink mb-1.5">
                  Phòng ban lưu trữ <span className="text-red-500">*</span>
                </label>
                <select
                  value={departmentId}
                  onChange={(e) => setDepartmentId(e.target.value)}
                  className="w-full px-3.5 py-2.5 rounded-xl border border-line bg-canvas text-sm"
                >
                  {departments.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.name}
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-xs font-semibold text-ink mb-1.5">
                  Chọn tệp tài liệu <span className="text-red-500">*</span>
                </label>
                <label className="flex items-center gap-2 px-3.5 py-2 rounded-xl border border-dashed border-brand/50 bg-sidebar/50 hover:bg-sidebar cursor-pointer text-sm text-ink truncate">
                  <FileUp className="w-4 h-4 text-brand shrink-0" />
                  <span className="truncate">
                    {selectedFile ? selectedFile.name : "Chọn tệp từ máy tính..."}
                  </span>
                  <input
                    type="file"
                    accept=".pdf,.docx,.md,.txt,.png,.jpg,.jpeg"
                    onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
                    className="hidden"
                  />
                </label>
              </div>
            </div>

            <label className="flex items-start gap-2.5 p-3.5 rounded-xl border border-amber-200/80 bg-amber-50/50 cursor-pointer text-xs text-amber-900">
              <input
                type="checkbox"
                checked={sensitiveDeclared}
                onChange={(e) => setSensitiveDeclared(e.target.checked)}
                className="mt-0.5 rounded border-amber-400"
              />
              <span>
                <strong>Khai báo tài liệu nhạy cảm / chứa thông tin cá nhân:</strong> Hệ thống sẽ
                chặn gửi ảnh scan lên dịch vụ OCR bên ngoài để bảo vệ bí mật dữ liệu.
              </span>
            </label>

            <div className="flex justify-end">
              <button
                type="submit"
                disabled={analyzing || !selectedFile}
                className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold disabled:opacity-50"
              >
                <Sparkles className={`w-4 h-4 ${analyzing ? "animate-spin" : ""}`} />
                <span>{analyzing ? "Đang phân tích..." : "Phân tích tệp"}</span>
              </button>
            </div>
          </form>

          {/* Kết quả phân tích & Xem trước bên cột trái */}
          {analysis && (
            <div className="rounded-2xl border border-line bg-canvas p-6 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2 text-sm font-semibold text-ink">
                  <FileText className="w-4 h-4 text-ai" />
                  <span>{analysis.originalFilename}</span>
                  <StatusBadge variant="neutral">{analysis.pageCount} trang</StatusBadge>
                </div>

                <div className="flex items-center gap-1 rounded-xl bg-sidebar p-1 text-xs">
                  <button
                    type="button"
                    onClick={() => setPreviewMode("preview")}
                    className={`px-3 py-1 rounded-lg font-medium ${
                      previewMode === "preview" ? "bg-canvas text-ink shadow-xs" : "text-ink-muted"
                    }`}
                  >
                    Xem trước
                  </button>
                  <button
                    type="button"
                    onClick={() => setPreviewMode("edit")}
                    className={`px-3 py-1 rounded-lg font-medium ${
                      previewMode === "edit" ? "bg-canvas text-ink shadow-xs" : "text-ink-muted"
                    }`}
                  >
                    Sửa nội dung
                  </button>
                </div>
              </div>

              {/* Cảnh báo PII cục bộ */}
              {analysis.piiScan.piiDetected ? (
                <div className="rounded-xl border border-amber-200 bg-amber-50/70 p-4 space-y-1.5 text-xs text-amber-900">
                  <div className="font-semibold flex items-center gap-1.5">
                    <ShieldAlert className="w-4 h-4 text-amber-600" />
                    <span>Phát hiện {analysis.piiScan.flags.length} dấu hiệu dữ liệu nhạy cảm</span>
                  </div>
                  <p>
                    {analysis.piiScan.flags
                      .map((f) => `${f.type} (dòng ${f.lineNumbers.join(", ")})`)
                      .join(" • ")}
                  </p>
                  {analysis.piiScan.forceRestricted && (
                    <p className="font-semibold text-red-700">
                      Chính sách bảo mật đã tự động đặt phạm vi Hạn chế và tắt lập chỉ mục AI.
                    </p>
                  )}
                </div>
              ) : (
                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 px-4 py-2.5 text-xs text-emerald-900 flex items-center gap-2">
                  <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                  <span>Không phát hiện dữ liệu cá nhân nhạy cảm trong nội dung trích xuất.</span>
                </div>
              )}

              {previewMode === "preview" ? (
                <div
                  className="max-h-[420px] overflow-y-auto p-4 rounded-xl border border-line bg-sidebar/30 text-sm"
                  dangerouslySetInnerHTML={{ __html: safePreviewHtml }}
                />
              ) : (
                <textarea
                  rows={14}
                  value={contentMarkdown}
                  onChange={(e) => setContentMarkdown(e.target.value)}
                  className="w-full p-4 rounded-xl border border-line font-mono text-sm focus:outline-none focus:border-brand"
                />
              )}
            </div>
          )}
        </div>

        {/* Cột phải (5/12): Tài liệu trùng + 2 lựa chọn + Metadata + Scorecard + Commit */}
        <div className="xl:col-span-5 space-y-5">
          {analysis ? (
            <form
              onSubmit={handleCommit}
              className="rounded-2xl border border-line bg-canvas p-6 space-y-5"
            >
              <h2 className="font-semibold text-ink flex items-center gap-2">
                <Layers className="w-4 h-4 text-brand" />
                <span>Bước 2: Xác nhận lưu & Lập chỉ mục</span>
              </h2>

              {commitError && <ErrorBanner error={commitError} />}

              {commitResult && (
                <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 space-y-2 text-xs text-emerald-900">
                  <div className="font-semibold flex items-center gap-1.5 text-sm">
                    <CheckCircle2 className="w-4 h-4 text-emerald-600" />
                    <span>Đã lưu phiên bản {commitResult.versionLabel} thành công!</span>
                  </div>
                  <p>{commitResult.message}</p>
                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <Link
                      to={`/documents/${commitResult.documentId}`}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-700 text-white font-semibold"
                    >
                      <span>Mở tài liệu</span>
                      <ArrowRight className="w-3.5 h-3.5" />
                    </Link>

                    {commitResult.indexStatus === "FAILED" && (
                      <button
                        type="button"
                        disabled={retrying}
                        onClick={handleRetryIndexAfterCommit}
                        className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-amber-400 bg-white text-amber-900 font-semibold"
                      >
                        <RefreshCw className={`w-3.5 h-3.5 ${retrying ? "animate-spin" : ""}`} />
                        <span>{retrying ? "Đang thử lại..." : "Thử lại chỉ mục AI"}</span>
                      </button>
                    )}
                  </div>
                </div>
              )}

              {/* Phát hiện tài liệu cũ kèm link & 2 lựa chọn */}
              {analysis.matchedDocument && (
                <div className="rounded-xl border border-brand/40 bg-brand-soft/40 p-4 space-y-3 text-xs">
                  <div className="flex items-start gap-2 text-ink">
                    <AlertTriangle className="w-4 h-4 text-brand shrink-0 mt-0.5" />
                    <div className="space-y-1">
                      <div className="font-semibold">
                        Phát hiện tài liệu tương đồng trong kho
                      </div>
                      <p className="text-ink-muted">
                        Tài liệu{" "}
                        <strong className="text-ink">{analysis.matchedDocument.title}</strong> (
                        {analysis.matchedDocument.currentVersionLabel}) — mức khớp{" "}
                        {Math.round(analysis.matchedDocument.similarityScore * 100)}%.
                      </p>
                      <Link
                        to={analysis.matchedDocument.documentUrl}
                        target="_blank"
                        className="inline-flex items-center gap-1 text-brand font-semibold hover:underline"
                      >
                        <span>Xem tài liệu gốc trước khi quyết định</span>
                        <ExternalLink className="w-3 h-3" />
                      </Link>
                    </div>
                  </div>

                  <div className="grid grid-cols-1 gap-2 pt-1">
                    <label className="flex items-center gap-2 p-2.5 rounded-lg bg-canvas border border-line cursor-pointer">
                      <input
                        type="radio"
                        name="commitAction"
                        checked={action === "UPDATE_VERSION"}
                        onChange={() => {
                          setAction("UPDATE_VERSION");
                          setTargetDocumentId(analysis.matchedDocument?.documentId ?? "");
                        }}
                      />
                      <span>
                        <strong>Cập nhật phiên bản mới</strong> (giữ lại bản cũ trong lịch sử)
                      </span>
                    </label>
                    <label className="flex items-center gap-2 p-2.5 rounded-lg bg-canvas border border-line cursor-pointer">
                      <input
                        type="radio"
                        name="commitAction"
                        checked={action === "CREATE_NEW"}
                        onChange={() => setAction("CREATE_NEW")}
                      />
                      <span>
                        <strong>Tạo tài liệu mới hoàn toàn</strong>
                      </span>
                    </label>
                  </div>
                </div>
              )}

              {/* Metadata gợi ý */}
              <div className="space-y-3">
                <div>
                  <label className="block text-xs font-semibold text-ink mb-1">
                    Tiêu đề <span className="text-red-500">*</span>
                  </label>
                  <input
                    type="text"
                    value={title}
                    onChange={(e) => setTitle(e.target.value)}
                    className="w-full px-3.5 py-2 rounded-xl border border-line text-sm"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs font-semibold text-ink mb-1">Loại tài liệu</label>
                    <select
                      value={docType}
                      onChange={(e) => setDocType(e.target.value as DocType)}
                      className="w-full px-3 py-2 rounded-xl border border-line text-sm"
                    >
                      <option value="POLICY">Chính sách</option>
                      <option value="SOP">Quy trình (SOP)</option>
                      <option value="TEMPLATE">Biểu mẫu</option>
                      <option value="GUIDE">Hướng dẫn</option>
                      <option value="OTHER">Khác</option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-ink mb-1">Phạm vi</label>
                    <select
                      value={securityLevel}
                      disabled={analysis.piiScan.forceRestricted}
                      onChange={(e) => setSecurityLevel(e.target.value as SecurityLevel)}
                      className="w-full px-3 py-2 rounded-xl border border-line text-sm disabled:bg-sidebar"
                    >
                      <option value="PUBLIC_ORG">Toàn công ty</option>
                      <option value="DEPARTMENT">Phòng ban</option>
                      <option value="RESTRICTED">Hạn chế</option>
                    </select>
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-semibold text-ink mb-1">Thẻ phân loại (cách nhau dấu phẩy)</label>
                  <input
                    type="text"
                    value={tagsInput}
                    onChange={(e) => setTagsInput(e.target.value)}
                    placeholder="nhân sự, quy trình, hoàn ứng"
                    className="w-full px-3.5 py-2 rounded-xl border border-line text-sm"
                  />
                </div>

                {action === "UPDATE_VERSION" && (
                  <div>
                    <label className="block text-xs font-semibold text-ink mb-1">Ghi chú phiên bản mới</label>
                    <input
                      type="text"
                      value={changeNote}
                      onChange={(e) => setChangeNote(e.target.value)}
                      placeholder="Cập nhật định mức mới..."
                      className="w-full px-3.5 py-2 rounded-xl border border-line text-sm"
                    />
                  </div>
                )}
              </div>

              {/* Đánh giá sẵn sàng nội dung (Scorecard sơ bộ) */}
              <div className="rounded-xl border border-line bg-sidebar/40 p-3.5 space-y-2 text-xs">
                <div className="flex items-center justify-between font-semibold text-ink">
                  <span>Đánh giá độ sẵn sàng tài liệu</span>
                  <span className="text-brand">{readinessChecks.score}/4 đạt</span>
                </div>
                <div className="grid grid-cols-2 gap-1.5 text-ink-muted">
                  <span>{readinessChecks.hasTitle ? "✓" : "•"} Tiêu đề rõ ràng</span>
                  <span>{readinessChecks.hasStructure ? "✓" : "•"} Có phân mục (#)</span>
                  <span>{readinessChecks.hasEnoughBody ? "✓" : "•"} Nội dung đầy đủ</span>
                  <span>{readinessChecks.piiSafe ? "✓" : "•"} An toàn dữ liệu nhạy cảm</span>
                </div>
              </div>

              <div className="space-y-2 text-xs text-ink">
                <label className="flex items-center gap-2 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={aiIndexable}
                    disabled={analysis.piiScan.forceRestricted}
                    onChange={(e) => setAiIndexable(e.target.checked)}
                  />
                  <span>Cho phép AI lập chỉ mục tìm kiếm ngữ nghĩa</span>
                </label>

                {isOwnerOrAdmin && (
                  <label className="flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={publish}
                      onChange={(e) => setPublish(e.target.checked)}
                    />
                    <span>Xuất bản chính thức ngay sau khi lưu</span>
                  </label>
                )}
              </div>

              <button
                type="submit"
                disabled={committing || !title.trim() || !contentMarkdown.trim()}
                className="w-full py-2.5 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold disabled:opacity-50"
              >
                {committing ? "Đang lưu & Lập chỉ mục..." : "Xác nhận lưu tài liệu"}
              </button>
            </form>
          ) : (
            <div className="rounded-2xl border border-dashed border-line bg-sidebar/30 p-8 text-center space-y-2">
              <Sparkles className="w-8 h-8 text-ai/60 mx-auto" />
              <div className="font-semibold text-sm text-ink">
                Chờ phân tích tệp bên cột trái
              </div>
              <p className="text-xs text-ink-muted leading-relaxed">
                Sau khi phân tích, hệ thống sẽ tự động gợi ý tiêu đề, phân loại, cảnh báo tài liệu
                trùng lặp và chuẩn bị sẵn biểu mẫu lưu ở đây.
              </p>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
