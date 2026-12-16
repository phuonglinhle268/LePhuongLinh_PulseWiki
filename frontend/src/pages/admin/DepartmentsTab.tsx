/**
 * Tab Quản lý Phòng ban cố định (Spaces) dành cho Quản trị Công ty.
 *
 * - Tạo mới, chỉnh sửa và xóa phòng ban (tự động đồng bộ cây phòng ban ở Sidebar).
 * - Hiển thị lỗi nhập liệu đỏ ngay dưới trường tên phòng ban khi bỏ trống.
 * - Bảo vệ dữ liệu: chặn xóa nếu phòng ban đang chứa tài liệu hoạt động.
 */

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { FolderKanban, Loader2, Pencil, Plus, Trash2, X } from "lucide-react";
import {
  createDepartmentApi,
  deleteDepartmentApi,
  listDepartmentsApi,
  updateDepartmentApi,
} from "../../api/org.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type { Department } from "../../types/org.types";
import { formatDateVn } from "../../utils/format";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { EmptyState } from "../../components/common/EmptyState";

/** Tab quản trị Phòng ban cố định. */
export function DepartmentsTab() {
  const { refreshDepartments } = useAuth();

  const [departments, setDepartments] = useState<Department[]>([]);
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState<unknown>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // State modal thêm / sửa phòng ban
  const [modalOpen, setModalOpen] = useState(false);
  const [editingDept, setEditingDept] = useState<Department | null>(null);
  const [nameInput, setNameInput] = useState("");
  const [descInput, setDescInput] = useState("");
  const [nameError, setNameError] = useState<string | undefined>(undefined);
  const [saving, setSaving] = useState(false);
  const [modalError, setModalError] = useState<unknown>(null);

  // State xác nhận xóa phòng ban
  const [deletingDept, setDeletingDept] = useState<Department | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<unknown>(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const list = await listDepartmentsApi();
      setDepartments(list);
    } catch (err) {
      setPageError(err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  function openCreateModal() {
    setEditingDept(null);
    setNameInput("");
    setDescInput("");
    setNameError(undefined);
    setModalError(null);
    setModalOpen(true);
  }

  function openEditModal(dept: Department) {
    setEditingDept(dept);
    setNameInput(dept.name);
    setDescInput(dept.description ?? "");
    setNameError(undefined);
    setModalError(null);
    setModalOpen(true);
  }

  async function handleSaveDepartment(event: FormEvent) {
    event.preventDefault();
    setModalError(null);

    const trimmedName = nameInput.trim();
    if (!trimmedName) {
      setNameError("Tên phòng ban không được để trống.");
      return;
    }

    setSaving(true);
    try {
      if (editingDept) {
        await updateDepartmentApi(editingDept.id, {
          name: trimmedName,
          description: descInput.trim() || undefined,
        });
        setActionSuccess(`Đã cập nhật phòng ban "${trimmedName}".`);
      } else {
        await createDepartmentApi({
          name: trimmedName,
          description: descInput.trim() || undefined,
        });
        setActionSuccess(`Đã tạo phòng ban mới "${trimmedName}".`);
      }

      setModalOpen(false);
      await loadData();
      await refreshDepartments();
    } catch (err) {
      setModalError(err);
    } finally {
      setSaving(false);
    }
  }

  async function handleConfirmDelete() {
    if (!deletingDept) return;
    setDeleting(true);
    setDeleteError(null);

    try {
      await deleteDepartmentApi(deletingDept.id);
      setActionSuccess(`Đã xóa phòng ban "${deletingDept.name}".`);
      setDeletingDept(null);
      await loadData();
      await refreshDepartments();
    } catch (err) {
      if (err instanceof ApiError && err.error === "DEPARTMENT_HAS_ACTIVE_DOCS") {
        const details = err.getDetailObject();
        const activeCount = details?.activeDocumentCount;
        setDeleteError(
          new ApiError({
            timestamp: new Date().toISOString(),
            status: err.status,
            error: err.error,
            message:
              typeof activeCount === "number"
                ? `${err.message} (Hiện còn ${activeCount} tài liệu đang hoạt động trong phòng ban này.)`
                : err.message,
            details: err.details,
          })
        );
      } else {
        setDeleteError(err);
      }
    } finally {
      setDeleting(false);
    }
  }

  return (
    <div className="space-y-5">
      {/* Thanh tiêu đề & nút thêm phòng ban */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-ink">Phòng ban cố định</h2>
          <p className="text-xs text-ink-muted mt-0.5">
            Mỗi tài liệu đều thuộc 1 phòng ban để kiểm soát quyền truy cập và phạm vi trả lời của AI.
          </p>
        </div>

        <button
          type="button"
          onClick={openCreateModal}
          className="btn-editorial-primary inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white text-sm font-semibold shadow-md shadow-brand/20 self-start sm:self-auto transition-all"
        >
          <Plus className="w-4 h-4" />
          <span>Thêm phòng ban</span>
        </button>
      </div>

      {actionSuccess && (
        <div className="animate-pop-in rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-800 flex items-center justify-between">
          <span>{actionSuccess}</span>
          <button
            type="button"
            onClick={() => setActionSuccess(null)}
            className="text-emerald-700 hover:text-emerald-900 p-0.5 rounded"
            aria-label="Đóng thông báo"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {pageError !== null && (
        <ErrorBanner error={pageError} onDismiss={() => setPageError(null)} />
      )}

      {/* Bảng danh sách phòng ban */}
      {loading ? (
        <LoadingState message="Đang tải danh sách phòng ban..." />
      ) : departments.length === 0 ? (
        <EmptyState
          title="Chưa có phòng ban nào"
          description="Tạo phòng ban đầu tiên (VD: Nhân sự, Kỹ thuật, Tài chính) để bắt đầu phân nhóm tri thức nội bộ."
          action={
            <button
              type="button"
              onClick={openCreateModal}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-medium"
            >
              <Plus className="w-4 h-4" />
              <span>Tạo phòng ban đầu tiên</span>
            </button>
          }
        />
      ) : (
        <div className="rounded-2xl border border-line/80 overflow-hidden bg-white/95 shadow-[0_12px_32px_-16px_rgba(28,25,23,0.08)]">
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-sidebar border-b border-line text-xs uppercase text-ink-muted">
                <tr>
                  <th className="px-4 py-3 font-semibold">Tên phòng ban</th>
                  <th className="px-4 py-3 font-semibold">Mô tả</th>
                  <th className="px-4 py-3 font-semibold">Ngày tạo</th>
                  <th className="px-4 py-3 font-semibold text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {departments.map((dept) => (
                  <tr key={dept.id} className="hover:bg-sidebar/50 transition-colors">
                    <td className="px-4 py-3.5 font-medium text-ink">
                      <div className="flex items-center gap-2.5">
                        <div className="w-8 h-8 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0">
                          <FolderKanban className="w-4 h-4" />
                        </div>
                        <span>{dept.name}</span>
                      </div>
                    </td>
                    <td className="px-4 py-3.5 text-ink-muted max-w-md">
                      {dept.description || (
                        <span className="italic text-ink-muted/60">Chưa có mô tả</span>
                      )}
                    </td>
                    <td className="px-4 py-3.5 text-ink-muted whitespace-nowrap">
                      {formatDateVn(dept.createdAt)}
                    </td>
                    <td className="px-4 py-3.5 text-right whitespace-nowrap">
                      <div className="inline-flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() => openEditModal(dept)}
                          className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
                          title="Chỉnh sửa phòng ban"
                          aria-label={`Chỉnh sửa phòng ban ${dept.name}`}
                        >
                          <Pencil className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setDeletingDept(dept);
                            setDeleteError(null);
                          }}
                          className="p-1.5 rounded-lg text-ink-muted hover:text-rose-700 hover:bg-rose-50 transition-colors"
                          title="Xóa phòng ban"
                          aria-label={`Xóa phòng ban ${dept.name}`}
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal Thêm / Sửa phòng ban */}
      {modalOpen && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setModalOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">
                {editingDept ? "Chỉnh sửa phòng ban" : "Thêm phòng ban mới"}
              </h3>
              <button
                type="button"
                onClick={() => setModalOpen(false)}
                aria-label="Đóng hộp thoại"
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSaveDepartment} className="p-6 space-y-4" noValidate>
              {modalError !== null && (
                <ErrorBanner error={modalError} onDismiss={() => setModalError(null)} />
              )}

              <div className="space-y-1.5">
                <label htmlFor="dept-name" className="block text-xs font-medium text-ink">
                  Tên phòng ban <span className="text-rose-600">*</span>
                </label>
                <input
                  id="dept-name"
                  type="text"
                  value={nameInput}
                  onChange={(e) => {
                    setNameInput(e.target.value);
                    if (nameError) setNameError(undefined);
                  }}
                  placeholder="VD: Hành chính - Nhân sự"
                  className={`w-full rounded-xl border bg-canvas px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 ${
                    nameError
                      ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
                      : "border-line focus:ring-brand/20 focus:border-brand"
                  }`}
                />
                {nameError && (
                  <p role="alert" className="text-xs text-rose-600">
                    {nameError}
                  </p>
                )}
              </div>

              <div className="space-y-1.5">
                <label htmlFor="dept-desc" className="block text-xs font-medium text-ink">
                  Mô tả phạm vi tri thức
                </label>
                <textarea
                  id="dept-desc"
                  rows={3}
                  value={descInput}
                  onChange={(e) => setDescInput(e.target.value)}
                  placeholder="VD: Quy định chấm công, nghỉ phép, hướng dẫn hội nhập nhân sự mới..."
                  className="w-full rounded-xl border border-line px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand"
                />
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setModalOpen(false)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={saving}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-medium disabled:opacity-60"
                >
                  {saving && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>{editingDept ? "Lưu thay đổi" : "Tạo phòng ban"}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal xác nhận xóa phòng ban */}
      {deletingDept && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setDeletingDept(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Xác nhận xóa phòng ban</h3>
              <button
                type="button"
                onClick={() => setDeletingDept(null)}
                aria-label="Đóng hộp thoại"
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-6 space-y-4">
              {deleteError !== null && (
                <ErrorBanner error={deleteError} onDismiss={() => setDeleteError(null)} />
              )}

              <p className="text-sm text-ink leading-relaxed">
                Bạn có chắc muốn ngừng sử dụng phòng ban <strong>{deletingDept.name}</strong>? Hệ
                thống sẽ tự động giữ lại nếu phòng ban vẫn đang chứa tài liệu hoạt động.
              </p>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setDeletingDept(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  Đóng
                </button>
                <button
                  type="button"
                  disabled={deleting}
                  onClick={handleConfirmDelete}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-sm font-medium disabled:opacity-60"
                >
                  {deleting && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Xác nhận xóa</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
