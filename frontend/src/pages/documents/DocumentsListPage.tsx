/**
 * Trang Danh sách Kho Tài liệu Wiki nội bộ (/documents) — KAN-51.
 * Hỗ trợ lọc theo phòng ban, trạng thái, tìm kiếm từ khóa và khởi tạo bài viết Wiki mới.
 */

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import {
  BookOpen,
  FilePlus2,
  Filter,
  Lock,
  Search,
  Sparkles,
  Upload,
  X,
} from "lucide-react";
import { createDocument, listDocuments } from "../../api/document.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type {
  DocType,
  DocumentStatus,
  DocumentSummary,
  IndexStatus,
  SecurityLevel,
} from "../../types/document.types";
import { formatDateTimeVn } from "../../utils/format";
import { EmptyState } from "../../components/common/EmptyState";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { StatusBadge } from "../../components/common/StatusBadge";

const DOC_TYPE_LABELS: Record<DocType, string> = {
  POLICY: "Chính sách",
  SOP: "Quy trình (SOP)",
  TEMPLATE: "Biểu mẫu",
  GUIDE: "Hướng dẫn",
  OTHER: "Khác",
};

const SECURITY_LABELS: Record<SecurityLevel, string> = {
  PUBLIC_ORG: "Toàn công ty",
  DEPARTMENT: "Phòng ban",
  RESTRICTED: "Hạn chế",
};

function renderDocStatusBadge(status: DocumentStatus) {
  switch (status as string) {
    case "VERIFIED":
      return <StatusBadge variant="success">Đã xác thực</StatusBadge>;
    case "DRAFT":
      return <StatusBadge variant="neutral">Bản nháp</StatusBadge>;
    case "NEEDS_REVIEW":
      return <StatusBadge variant="warning">Cần rà soát</StatusBadge>;
    case "CONFLICT":
      return <StatusBadge variant="danger">Xung đột nội dung</StatusBadge>;
    case "ARCHIVED":
      return <StatusBadge variant="neutral">Đã lưu trữ</StatusBadge>;
    default:
      return <StatusBadge variant="neutral">{status}</StatusBadge>;
  }
}

function renderIndexBadge(indexStatus: IndexStatus) {
  switch (indexStatus) {
    case "INDEXED":
      return <StatusBadge variant="ai">AI đã lập chỉ mục</StatusBadge>;
    case "PENDING":
      return <StatusBadge variant="warning">Đang lập chỉ mục</StatusBadge>;
    case "FAILED":
      return <StatusBadge variant="danger">Lỗi lập chỉ mục</StatusBadge>;
    default:
      return <StatusBadge variant="neutral">Không lập chỉ mục</StatusBadge>;
  }
}

export function DocumentsListPage() {
  const { user, departments } = useAuth();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();

  const [documents, setDocuments] = useState<DocumentSummary[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [departmentFilter, setDepartmentFilter] = useState(
    searchParams.get("departmentId") ?? ""
  );
  const [statusFilter, setStatusFilter] = useState<DocumentStatus | "">("");
  const [searchText, setSearchText] = useState("");

  // Modal tạo mới tài liệu Wiki
  const [createOpen, setCreateOpen] = useState(false);
  const [newTitle, setNewTitle] = useState("");
  const [newDeptId, setNewDeptId] = useState("");
  const [newDocType, setNewDocType] = useState<DocType>("SOP");
  const [newSecurity, setNewSecurity] = useState<SecurityLevel>("DEPARTMENT");
  const [newAiIndexable, setNewAiIndexable] = useState(true);
  const [newPublish, setNewPublish] = useState(false);
  const [newContent, setNewContent] = useState("");
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);

  const canCreate = user?.role !== "VIEWER";
  const canPublishDirectly = user?.role === "COMPANY_ADMIN" || user?.role === "DOC_OWNER";

  const loadDocuments = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await listDocuments({
        departmentId: departmentFilter || undefined,
        status: statusFilter,
        search: searchText,
        page,
        size: 15,
      });
      setDocuments(res.items);
      setTotalElements(res.totalElements);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không thể tải danh sách tài liệu.");
    } finally {
      setLoading(false);
    }
  }, [departmentFilter, statusFilter, searchText, page]);

  useEffect(() => {
    void loadDocuments();
  }, [loadDocuments]);

  useEffect(() => {
    if (departments.length > 0 && !newDeptId) {
      setNewDeptId(departments[0].id);
    }
  }, [departments, newDeptId]);

  function handleDepartmentChange(value: string) {
    setDepartmentFilter(value);
    setPage(0);
    if (value) {
      setSearchParams({ departmentId: value });
    } else {
      setSearchParams({});
    }
  }

  async function handleCreateDocument(event: FormEvent) {
    event.preventDefault();
    setCreateError(null);
    if (!newTitle.trim() || !newContent.trim() || !newDeptId) {
      setCreateError("Vui lòng nhập đầy đủ tiêu đề, phòng ban và nội dung tài liệu.");
      return;
    }

    setCreating(true);
    try {
      const created = await createDocument({
        departmentId: newDeptId,
        title: newTitle.trim(),
        docType: newDocType,
        securityLevel: newSecurity,
        aiIndexable: newAiIndexable,
        contentMarkdown: newContent,
        publish: canPublishDirectly ? newPublish : false,
      });
      setCreateOpen(false);
      navigate(`/documents/${created.id}`);
    } catch (err) {
      if (err instanceof ApiError) {
        setCreateError(err.message);
      } else {
        setCreateError("Không thể tạo tài liệu mới. Vui lòng thử lại.");
      }
    } finally {
      setCreating(false);
    }
  }

  const departmentNameMap = new Map(departments.map((d) => [d.id, d.name]));

  return (
    <div className="space-y-6 animate-fade-up">
      {/* Tiêu đề & Nút hành động */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-ink tracking-tight flex items-center gap-2.5">
            <BookOpen className="w-6 h-6 text-brand" />
            <span>Kho Wiki nội bộ</span>
          </h1>
          <p className="text-sm text-ink-muted mt-1">
            Tra cứu quy trình, chính sách đã xác thực và theo dõi lịch sử phiên bản minh bạch.
          </p>
        </div>

        {canCreate && (
          <div className="flex flex-wrap items-center gap-2.5">
            <Link
              to="/idp/upload"
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl border border-ai/40 bg-ai-soft/60 text-ai hover:bg-ai-soft font-semibold text-sm transition-colors"
            >
              <Upload className="w-4 h-4" />
              <span>Tải lên thông minh</span>
            </Link>
            <button
              type="button"
              onClick={() => {
                setCreateError(null);
                setCreateOpen(true);
              }}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-brand hover:bg-brand-hover text-white font-semibold text-sm shadow-sm shadow-brand/20 transition-colors"
            >
              <FilePlus2 className="w-4 h-4" />
              <span>Soạn tài liệu mới</span>
            </button>
          </div>
        )}
      </div>

      {/* Bộ lọc tìm kiếm */}
      <div className="rounded-2xl border border-line bg-sidebar/50 p-4 flex flex-col md:flex-row gap-3">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-ink-muted absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchText}
            onChange={(e) => {
              setSearchText(e.target.value);
              setPage(0);
            }}
            placeholder="Tìm theo tiêu đề tài liệu..."
            className="w-full pl-10 pr-4 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="flex items-center gap-1.5 text-xs text-ink-muted">
            <Filter className="w-3.5 h-3.5" />
          </div>
          <select
            value={departmentFilter}
            onChange={(e) => handleDepartmentChange(e.target.value)}
            aria-label="Lọc theo phòng ban"
            className="px-3 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
          >
            <option value="">Tất cả phòng ban</option>
            {departments.map((dept) => (
              <option key={dept.id} value={dept.id}>
                {dept.name}
              </option>
            ))}
          </select>

          <select
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as DocumentStatus | "");
              setPage(0);
            }}
            aria-label="Lọc theo trạng thái"
            className="px-3 py-2 rounded-xl bg-canvas border border-line text-sm text-ink focus:outline-none focus:border-brand"
          >
            <option value="">Mọi trạng thái</option>
            <option value="VERIFIED">Đã xác thực</option>
            <option value="DRAFT">Bản nháp</option>
            <option value="NEEDS_REVIEW">Cần rà soát</option>
            <option value="ARCHIVED">Đã lưu trữ</option>
          </select>
        </div>
      </div>

      {error && <ErrorBanner error={error} />}

      {loading ? (
        <LoadingState message="Đang tải danh sách tài liệu..." />
      ) : documents.length === 0 ? (
        <EmptyState
          title="Chưa có tài liệu phù hợp"
          description="Hãy điều chỉnh bộ lọc hoặc soạn thảo tài liệu mới / tải tệp lên qua Smart Upload."
        />
      ) : (
        <div className="rounded-2xl border border-line bg-canvas overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-sidebar/70 border-b border-line text-xs font-semibold uppercase tracking-wider text-ink-muted">
                <tr>
                  <th className="px-5 py-3.5">Tài liệu</th>
                  <th className="px-4 py-3.5">Phòng ban</th>
                  <th className="px-4 py-3.5">Phiên bản</th>
                  <th className="px-4 py-3.5">Trạng thái</th>
                  <th className="px-4 py-3.5">Chỉ mục AI</th>
                  <th className="px-4 py-3.5 text-right">Cập nhật</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {documents.map((doc) => (
                  <tr
                    key={doc.id}
                    className="hover:bg-sidebar/40 transition-colors group"
                  >
                    <td className="px-5 py-4">
                      <Link
                        to={`/documents/${doc.id}`}
                        className="font-semibold text-ink group-hover:text-brand transition-colors block"
                      >
                        {doc.title}
                      </Link>
                      <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-ink-muted">
                        <span>{DOC_TYPE_LABELS[doc.docType]}</span>
                        <span>•</span>
                        <span className="inline-flex items-center gap-1">
                          {doc.securityLevel === "RESTRICTED" && (
                            <Lock className="w-3 h-3 text-amber-600" />
                          )}
                          {SECURITY_LABELS[doc.securityLevel]}
                        </span>
                      </div>
                    </td>
                    <td className="px-4 py-4 text-ink-muted">
                      {departmentNameMap.get(doc.departmentId) ?? "Phòng ban"}
                    </td>
                    <td className="px-4 py-4">
                      <span className="px-2 py-0.5 rounded-md bg-sidebar border border-line font-mono text-xs font-semibold text-ink">
                        {doc.versionLabel ?? "v1.0"}
                      </span>
                    </td>
                    <td className="px-4 py-4 whitespace-nowrap">{renderDocStatusBadge(doc.status)}</td>
                    <td className="px-4 py-4 whitespace-nowrap">{renderIndexBadge(doc.indexStatus)}</td>
                    <td className="px-4 py-4 text-right text-xs text-ink-muted whitespace-nowrap">
                      {(() => {
                        const [timePart, datePart] = formatDateTimeVn(doc.updatedAt).split(" ");
                        return (
                          <div className="inline-flex flex-col items-end leading-tight tabular-nums">
                            <span className="text-ink-muted">{timePart}</span>
                            {datePart && <span>{datePart}</span>}
                          </div>
                        );
                      })()}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {totalPages > 1 && (
            <div className="px-5 py-3 border-t border-line bg-sidebar/30 flex items-center justify-between text-xs text-ink-muted">
              <span>Tổng {totalElements} tài liệu</span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={page === 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  className="px-3 py-1 rounded-lg border border-line bg-canvas disabled:opacity-40"
                >
                  Trước
                </button>
                <span>
                  Trang {page + 1} / {totalPages}
                </span>
                <button
                  type="button"
                  disabled={page + 1 >= totalPages}
                  onClick={() => setPage((p) => p + 1)}
                  className="px-3 py-1 rounded-lg border border-line bg-canvas disabled:opacity-40"
                >
                  Sau
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Modal soạn thảo tài liệu mới */}
      {createOpen && (
        <div className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="w-full max-w-2xl rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden animate-pop-in">
            <div className="px-6 py-4 border-b border-line flex items-center justify-between bg-sidebar/50">
              <div className="flex items-center gap-2 font-semibold text-ink">
                <Sparkles className="w-4 h-4 text-brand" />
                <span>Soạn tài liệu Wiki mới</span>
              </div>
              <button
                type="button"
                onClick={() => setCreateOpen(false)}
                className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container"
                aria-label="Đóng hộp thoại"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleCreateDocument} className="p-6 space-y-4 max-h-[80vh] overflow-y-auto">
              {createError && <ErrorBanner error={createError} />}

              <div>
                <label className="block text-xs font-semibold text-ink mb-1.5">
                  Tiêu đề tài liệu <span className="text-red-500">*</span>
                </label>
                <input
                  type="text"
                  value={newTitle}
                  onChange={(e) => setNewTitle(e.target.value)}
                  placeholder="Ví dụ: Quy trình hoàn ứng công tác phí 2026"
                  className="w-full px-3.5 py-2.5 rounded-xl border border-line bg-canvas text-sm focus:outline-none focus:border-brand"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-ink mb-1.5">
                    Phòng ban <span className="text-red-500">*</span>
                  </label>
                  <select
                    value={newDeptId}
                    onChange={(e) => setNewDeptId(e.target.value)}
                    className="w-full px-3 py-2.5 rounded-xl border border-line bg-canvas text-sm focus:outline-none focus:border-brand"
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
                    Loại tài liệu
                  </label>
                  <select
                    value={newDocType}
                    onChange={(e) => setNewDocType(e.target.value as DocType)}
                    className="w-full px-3 py-2.5 rounded-xl border border-line bg-canvas text-sm focus:outline-none focus:border-brand"
                  >
                    {Object.entries(DOC_TYPE_LABELS).map(([k, label]) => (
                      <option key={k} value={k}>
                        {label}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="block text-xs font-semibold text-ink mb-1.5">
                    Phạm vi truy cập
                  </label>
                  <select
                    value={newSecurity}
                    onChange={(e) => setNewSecurity(e.target.value as SecurityLevel)}
                    className="w-full px-3 py-2.5 rounded-xl border border-line bg-canvas text-sm focus:outline-none focus:border-brand"
                  >
                    {Object.entries(SECURITY_LABELS).map(([k, label]) => (
                      <option key={k} value={k}>
                        {label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold text-ink mb-1.5">
                  Nội dung Markdown <span className="text-red-500">*</span>
                </label>
                <textarea
                  rows={8}
                  value={newContent}
                  onChange={(e) => setNewContent(e.target.value)}
                  placeholder="# Mục tiêu&#10;Nhập nội dung quy trình hoặc chính sách tại đây..."
                  className="w-full px-3.5 py-2.5 rounded-xl border border-line bg-canvas font-mono text-sm focus:outline-none focus:border-brand"
                />
              </div>

              <div className="flex flex-wrap items-center gap-5 text-xs text-ink">
                <label className="inline-flex items-center gap-2 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={newAiIndexable}
                    onChange={(e) => setNewAiIndexable(e.target.checked)}
                    className="rounded border-line text-brand focus:ring-brand"
                  />
                  <span>Cho phép AI sử dụng để trả lời câu hỏi</span>
                </label>

                {canPublishDirectly && (
                  <label className="inline-flex items-center gap-2 cursor-pointer">
                    <input
                      type="checkbox"
                      checked={newPublish}
                      onChange={(e) => setNewPublish(e.target.checked)}
                      className="rounded border-line text-brand focus:ring-brand"
                    />
                    <span>Xuất bản chính thức ngay</span>
                  </label>
                )}
              </div>

              <div className="pt-2 flex justify-end gap-2.5">
                <button
                  type="button"
                  onClick={() => setCreateOpen(false)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink-muted hover:text-ink"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={creating}
                  className="px-5 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold disabled:opacity-50"
                >
                  {creating ? "Đang lưu..." : "Lưu tài liệu"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
