/**
 * Tab Quản lý Thành viên, Vai trò & Bàn giao khi nghỉ việc dành cho Quản trị Công ty.
 *
 * - Hiển thị lỗi nhập liệu đỏ ngay dưới từng ô khi thêm thành viên (kiểm tra đồng thời tất cả trường).
 * - Hỗ trợ nút Ẩn / Hiện mật khẩu khởi tạo.
 * - Khi vô hiệu hóa Chủ tài liệu (Doc Owner), cho phép chọn thành viên kế nhiệm để bàn giao tài liệu an toàn.
 */

import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import {
  AlertTriangle,
  Loader2,
  Pencil,
  UserCheck,
  UserPlus,
  UserX,
  X,
} from "lucide-react";
import {
  createUserApi,
  listDepartmentsApi,
  listUsersApi,
  updateUserApi,
} from "../../api/org.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type { Role } from "../../types/auth.types";
import type { Department, UserMember } from "../../types/org.types";
import {
  formatDateVn,
  ROLE_LABELS,
  USER_STATUS_LABELS,
} from "../../utils/format";
import {
  validateEmail,
  validateFullName,
  validatePassword,
} from "../../utils/validation";
import { StatusBadge } from "../../components/common/StatusBadge";
import { ErrorBanner } from "../../components/common/ErrorBanner";
import { LoadingState } from "../../components/common/LoadingState";
import { EmptyState } from "../../components/common/EmptyState";
import { PasswordInput } from "../../components/common/PasswordInput";

/** Các vai trò nội bộ được phép gán trong phạm vi Công ty. */
const ASSIGNABLE_ROLES: Role[] = ["COMPANY_ADMIN", "DOC_OWNER", "EDITOR", "VIEWER"];

interface CreateUserFieldErrors {
  fullName?: string;
  email?: string;
  password?: string;
  departmentIds?: string;
}

/** Tab quản trị Thành viên & Vai trò. */
export function UsersTab() {
  const { user: currentUser } = useAuth();

  const [users, setUsers] = useState<UserMember[]>([]);
  const [departments, setDepartments] = useState<Department[]>([]);
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState<unknown>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // Modal tạo thành viên mới
  const [createOpen, setCreateOpen] = useState(false);
  const [newFullName, setNewFullName] = useState("");
  const [newEmail, setNewEmail] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [newRole, setNewRole] = useState<Role>("EDITOR");
  const [newDeptIds, setNewDeptIds] = useState<string[]>([]);
  const [createFieldErrors, setCreateFieldErrors] = useState<CreateUserFieldErrors>({});
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<unknown>(null);

  // Modal chỉnh sửa vai trò & phòng ban
  const [editingMember, setEditingMember] = useState<UserMember | null>(null);
  const [editRole, setEditRole] = useState<Role>("EDITOR");
  const [editDeptIds, setEditDeptIds] = useState<string[]>([]);
  const [editDeptError, setEditDeptError] = useState<string | undefined>(undefined);
  const [savingEdit, setSavingEdit] = useState(false);
  const [editError, setEditError] = useState<unknown>(null);

  // Modal vô hiệu hóa & bàn giao tài liệu
  const [offboardingMember, setOffboardingMember] = useState<UserMember | null>(null);
  const [reassignOwnerId, setReassignOwnerId] = useState("");
  const [ownedDocWarningCount, setOwnedDocWarningCount] = useState<number | null>(null);
  const [offboarding, setOffboarding] = useState(false);
  const [offboardError, setOffboardError] = useState<unknown>(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const [userList, deptList] = await Promise.all([
        listUsersApi(),
        listDepartmentsApi(),
      ]);
      setUsers(userList);
      setDepartments(deptList);
    } catch (err) {
      setPageError(err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const deptNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const d of departments) {
      map.set(d.id, d.name);
    }
    return map;
  }, [departments]);

  const reassignmentCandidates = useMemo(() => {
    if (!offboardingMember) return [];
    return users.filter(
      (u) =>
        u.id !== offboardingMember.id &&
        u.status === "ACTIVE" &&
        (u.role === "COMPANY_ADMIN" || u.role === "DOC_OWNER")
    );
  }, [users, offboardingMember]);

  function openCreateModal() {
    setNewFullName("");
    setNewEmail("");
    setNewPassword("");
    setNewRole("EDITOR");
    setNewDeptIds(departments.length > 0 ? [departments[0].id] : []);
    setCreateFieldErrors({});
    setCreateError(null);
    setCreateOpen(true);
  }

  function openEditModal(member: UserMember) {
    setEditingMember(member);
    setEditRole(member.role);
    setEditDeptIds([...member.departmentIds]);
    setEditDeptError(undefined);
    setEditError(null);
  }

  function openOffboardModal(member: UserMember) {
    setOffboardingMember(member);
    setReassignOwnerId("");
    setOwnedDocWarningCount(null);
    setOffboardError(null);
  }

  function toggleDeptSelection(deptId: string, selected: string[], setter: (v: string[]) => void) {
    if (selected.includes(deptId)) {
      setter(selected.filter((id) => id !== deptId));
    } else {
      setter([...selected, deptId]);
    }
  }

  async function handleCreateUser(event: FormEvent) {
    event.preventDefault();
    setCreateError(null);

    const nextErrors: CreateUserFieldErrors = {};
    const nameErr = validateFullName(newFullName);
    if (nameErr) nextErrors.fullName = nameErr;

    const emailErr = validateEmail(newEmail);
    if (emailErr) nextErrors.email = emailErr;

    const pwdErr = validatePassword(newPassword);
    if (pwdErr) nextErrors.password = pwdErr;

    if (newDeptIds.length === 0) {
      nextErrors.departmentIds = "Phải gán ít nhất 1 phòng ban cho thành viên mới.";
    }

    setCreateFieldErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) {
      return;
    }

    setCreating(true);
    try {
      const created = await createUserApi({
        fullName: newFullName.trim(),
        email: newEmail.trim(),
        password: newPassword,
        role: newRole,
        departmentIds: newDeptIds,
      });
      setActionSuccess(
        `Đã thêm thành viên "${created.fullName}" (${ROLE_LABELS[created.role]}).`
      );
      setCreateOpen(false);
      await loadData();
    } catch (err) {
      setCreateError(err);
    } finally {
      setCreating(false);
    }
  }

  async function handleSaveEdit(event: FormEvent) {
    event.preventDefault();
    if (!editingMember) return;
    setEditError(null);

    if (editDeptIds.length === 0) {
      setEditDeptError("Thành viên phải thuộc ít nhất 1 phòng ban.");
      return;
    }

    setSavingEdit(true);
    try {
      const updated = await updateUserApi(editingMember.id, {
        role: editRole,
        departmentIds: editDeptIds,
      });
      setActionSuccess(
        `Đã cập nhật quyền cho "${updated.fullName}". Các phiên đăng nhập cũ của thành viên này đã được đăng xuất tự động.`
      );
      setEditingMember(null);
      await loadData();
    } catch (err) {
      setEditError(err);
    } finally {
      setSavingEdit(false);
    }
  }

  async function handleConfirmOffboard() {
    if (!offboardingMember) return;
    setOffboarding(true);
    setOffboardError(null);

    try {
      await updateUserApi(offboardingMember.id, {
        status: "DEACTIVATED",
        reassignOwnerId: reassignOwnerId || undefined,
      });
      setActionSuccess(
        `Đã vô hiệu hóa tài khoản "${offboardingMember.fullName}" và thu hồi toàn bộ quyền truy cập.`
      );
      setOffboardingMember(null);
      await loadData();
    } catch (err) {
      if (err instanceof ApiError) {
        const details = err.getDetailObject();
        if (typeof details?.ownedDocumentCount === "number") {
          setOwnedDocWarningCount(details.ownedDocumentCount);
        }
      }
      setOffboardError(err);
    } finally {
      setOffboarding(false);
    }
  }

  async function handleReactivate(member: UserMember) {
    setPageError(null);
    try {
      await updateUserApi(member.id, { status: "ACTIVE" });
      setActionSuccess(`Đã kích hoạt lại tài khoản "${member.fullName}".`);
      await loadData();
    } catch (err) {
      setPageError(err);
    }
  }

  return (
    <div className="space-y-5">
      {/* Thanh tiêu đề & nút thêm thành viên */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-ink">Thành viên &amp; Vai trò</h2>
          <p className="text-xs text-ink-muted mt-0.5">
            Mọi thay đổi vai trò, phòng ban hoặc vô hiệu hóa tài khoản đều có hiệu lực tức thì và
            tự động đăng xuất các phiên truy cập cũ.
          </p>
        </div>

        <button
          type="button"
          onClick={openCreateModal}
          className="btn-editorial-primary inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white text-sm font-semibold shadow-md shadow-brand/20 self-start sm:self-auto transition-all"
        >
          <UserPlus className="w-4 h-4" />
          <span>Thêm thành viên</span>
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

      {/* Bảng thành viên */}
      {loading ? (
        <LoadingState message="Đang tải danh sách thành viên..." />
      ) : users.length === 0 ? (
        <EmptyState
          title="Chưa có thành viên nào"
          description="Thêm thành viên để phân công Chủ tài liệu, Biên tập viên và Người xem theo từng phòng ban."
        />
      ) : (
        <div className="rounded-2xl border border-line/80 overflow-hidden bg-white/95 shadow-[0_12px_32px_-16px_rgba(28,25,23,0.08)]">
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-sidebar border-b border-line text-xs uppercase text-ink-muted">
                <tr>
                  <th className="px-4 py-3 font-semibold">Thành viên</th>
                  <th className="px-4 py-3 font-semibold">Vai trò</th>
                  <th className="px-4 py-3 font-semibold">Phòng ban</th>
                  <th className="px-4 py-3 font-semibold">Trạng thái</th>
                  <th className="px-4 py-3 font-semibold">Ngày tham gia</th>
                  <th className="px-4 py-3 font-semibold text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {users.map((member) => {
                  const isSelf = currentUser?.id === member.id;
                  return (
                    <tr key={member.id} className="hover:bg-sidebar/50 transition-colors">
                      <td className="px-4 py-3.5">
                        <div className="font-medium text-ink flex items-center gap-1.5">
                          <span>{member.fullName}</span>
                          {isSelf && <StatusBadge variant="neutral">Bạn</StatusBadge>}
                        </div>
                        <div className="text-xs text-ink-muted">{member.email}</div>
                      </td>
                      <td className="px-4 py-3.5 whitespace-nowrap">
                        <StatusBadge
                          variant={
                            member.role === "COMPANY_ADMIN"
                              ? "brand"
                              : member.role === "DOC_OWNER"
                                ? "ai"
                                : "neutral"
                          }
                        >
                          {ROLE_LABELS[member.role]}
                        </StatusBadge>
                      </td>
                      <td className="px-4 py-3.5">
                        <div className="flex flex-wrap gap-1">
                          {member.departmentIds.length === 0 ? (
                            <span className="text-xs text-ink-muted italic">Chưa gán</span>
                          ) : (
                            member.departmentIds.map((deptId) => (
                              <span
                                key={deptId}
                                className="px-2 py-0.5 rounded-md text-xs bg-surface-container text-ink"
                              >
                                {deptNameById.get(deptId) ?? "Phòng ban"}
                              </span>
                            ))
                          )}
                        </div>
                      </td>
                      <td className="px-4 py-3.5 whitespace-nowrap">
                        <StatusBadge
                          variant={member.status === "ACTIVE" ? "success" : "danger"}
                        >
                          {USER_STATUS_LABELS[member.status]}
                        </StatusBadge>
                      </td>
                      <td className="px-4 py-3.5 text-ink-muted whitespace-nowrap">
                        {formatDateVn(member.createdAt)}
                      </td>
                      <td className="px-4 py-3.5 text-right whitespace-nowrap">
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => openEditModal(member)}
                            className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
                            title="Sửa vai trò / phòng ban"
                            aria-label={`Sửa quyền ${member.fullName}`}
                          >
                            <Pencil className="w-4 h-4" />
                          </button>

                          {member.status === "ACTIVE" ? (
                            <button
                              type="button"
                              disabled={isSelf}
                              onClick={() => openOffboardModal(member)}
                              className="p-1.5 rounded-lg text-ink-muted hover:text-rose-700 hover:bg-rose-50 transition-colors disabled:opacity-30 disabled:cursor-not-allowed"
                              title={
                                isSelf
                                  ? "Không thể tự vô hiệu hóa chính mình"
                                  : "Vô hiệu hóa & thu hồi quyền"
                              }
                              aria-label={`Vô hiệu hóa ${member.fullName}`}
                            >
                              <UserX className="w-4 h-4" />
                            </button>
                          ) : (
                            <button
                              type="button"
                              onClick={() => handleReactivate(member)}
                              className="p-1.5 rounded-lg text-emerald-700 hover:bg-emerald-50 transition-colors"
                              title="Kích hoạt lại tài khoản"
                              aria-label={`Kích hoạt lại ${member.fullName}`}
                            >
                              <UserCheck className="w-4 h-4" />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal Thêm thành viên mới */}
      {createOpen && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setCreateOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-lg rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden max-h-[90vh] flex flex-col"
            onClick={(e) => e.stopPropagation()}
          >
            <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai shrink-0" />
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Thêm thành viên mới</h3>
              <button
                type="button"
                onClick={() => setCreateOpen(false)}
                aria-label="Đóng hộp thoại"
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form
              onSubmit={handleCreateUser}
              className="p-6 space-y-4 overflow-y-auto"
              noValidate
            >
              {createError !== null && (
                <ErrorBanner error={createError} onDismiss={() => setCreateError(null)} />
              )}

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label htmlFor="new-user-name" className="block text-xs font-medium text-ink">
                    Họ và tên <span className="text-rose-600">*</span>
                  </label>
                  <input
                    id="new-user-name"
                    type="text"
                    value={newFullName}
                    onChange={(e) => {
                      setNewFullName(e.target.value);
                      if (createFieldErrors.fullName) {
                        setCreateFieldErrors((prev) => ({ ...prev, fullName: undefined }));
                      }
                    }}
                    placeholder="VD: Trần Thu Hà"
                    className={`w-full rounded-xl border px-3 py-2.5 text-sm focus:outline-none focus:ring-2 ${
                      createFieldErrors.fullName
                        ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
                        : "border-line focus:ring-brand/20 focus:border-brand"
                    }`}
                  />
                  {createFieldErrors.fullName && (
                    <p role="alert" className="text-xs text-rose-600">
                      {createFieldErrors.fullName}
                    </p>
                  )}
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="new-user-email" className="block text-xs font-medium text-ink">
                    Email công ty <span className="text-rose-600">*</span>
                  </label>
                  <input
                    id="new-user-email"
                    type="email"
                    value={newEmail}
                    onChange={(e) => {
                      setNewEmail(e.target.value);
                      if (createFieldErrors.email) {
                        setCreateFieldErrors((prev) => ({ ...prev, email: undefined }));
                      }
                    }}
                    placeholder="VD: ha.tran@congty.vn"
                    className={`w-full rounded-xl border px-3 py-2.5 text-sm focus:outline-none focus:ring-2 ${
                      createFieldErrors.email
                        ? "border-rose-400 focus:border-rose-500 focus:ring-rose-200/70"
                        : "border-line focus:ring-brand/20 focus:border-brand"
                    }`}
                  />
                  {createFieldErrors.email && (
                    <p role="alert" className="text-xs text-rose-600">
                      {createFieldErrors.email}
                    </p>
                  )}
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label htmlFor="new-user-pwd" className="block text-xs font-medium text-ink">
                    Mật khẩu khởi tạo <span className="text-rose-600">*</span>
                  </label>
                  <PasswordInput
                    id="new-user-pwd"
                    value={newPassword}
                    onChange={(val) => {
                      setNewPassword(val);
                      if (createFieldErrors.password) {
                        setCreateFieldErrors((prev) => ({ ...prev, password: undefined }));
                      }
                    }}
                    placeholder="Tối thiểu 8 ký tự"
                    autoComplete="new-password"
                    error={createFieldErrors.password}
                  />
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="new-user-role" className="block text-xs font-medium text-ink">
                    Vai trò <span className="text-rose-600">*</span>
                  </label>
                  <select
                    id="new-user-role"
                    value={newRole}
                    onChange={(e) => setNewRole(e.target.value as Role)}
                    className="w-full rounded-xl border border-line px-3 py-2.5 text-sm bg-canvas focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand"
                  >
                    {ASSIGNABLE_ROLES.map((role) => (
                      <option key={role} value={role}>
                        {ROLE_LABELS[role]}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-ink">
                  Gán phòng ban (chọn tối thiểu 1) <span className="text-rose-600">*</span>
                </label>
                <div
                  className={`grid grid-cols-1 sm:grid-cols-2 gap-2 max-h-40 overflow-y-auto p-2 rounded-xl border bg-sidebar/40 ${
                    createFieldErrors.departmentIds ? "border-rose-400" : "border-line"
                  }`}
                >
                  {departments.map((dept) => {
                    const checked = newDeptIds.includes(dept.id);
                    return (
                      <label
                        key={dept.id}
                        className="flex items-center gap-2 px-2.5 py-1.5 rounded-lg hover:bg-canvas cursor-pointer text-sm"
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => {
                            toggleDeptSelection(dept.id, newDeptIds, setNewDeptIds);
                            if (createFieldErrors.departmentIds) {
                              setCreateFieldErrors((prev) => ({
                                ...prev,
                                departmentIds: undefined,
                              }));
                            }
                          }}
                          className="accent-brand rounded"
                        />
                        <span className="truncate">{dept.name}</span>
                      </label>
                    );
                  })}
                </div>
                {createFieldErrors.departmentIds && (
                  <p role="alert" className="text-xs text-rose-600">
                    {createFieldErrors.departmentIds}
                  </p>
                )}
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setCreateOpen(false)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={creating}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-medium disabled:opacity-60"
                >
                  {creating && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Tạo thành viên</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal Sửa vai trò & phòng ban */}
      {editingMember && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setEditingMember(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <div>
                <h3 className="text-base font-semibold text-ink">Cập nhật quyền truy cập</h3>
                <p className="text-xs text-ink-muted">{editingMember.fullName}</p>
              </div>
              <button
                type="button"
                onClick={() => setEditingMember(null)}
                aria-label="Đóng hộp thoại"
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSaveEdit} className="p-6 space-y-4">
              {editError !== null && (
                <ErrorBanner error={editError} onDismiss={() => setEditError(null)} />
              )}

              <div className="rounded-xl bg-amber-50 border border-amber-200 px-3.5 py-2.5 text-xs text-amber-900 flex items-start gap-2">
                <AlertTriangle className="w-4 h-4 text-amber-700 shrink-0 mt-0.5" />
                <span>
                  Khi lưu thay đổi vai trò hoặc phòng ban, các phiên đăng nhập hiện tại của thành
                  viên này sẽ tự động đăng xuất để áp dụng quyền mới ngay lập tức.
                </span>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-ink">Vai trò</label>
                <select
                  value={editRole}
                  onChange={(e) => setEditRole(e.target.value as Role)}
                  className="w-full rounded-xl border border-line px-3 py-2 text-sm bg-canvas focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand"
                >
                  {ASSIGNABLE_ROLES.map((role) => (
                    <option key={role} value={role}>
                      {ROLE_LABELS[role]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-ink">Phòng ban cố định</label>
                <div
                  className={`space-y-1 max-h-44 overflow-y-auto p-2 rounded-xl border bg-sidebar/40 ${
                    editDeptError ? "border-rose-400" : "border-line"
                  }`}
                >
                  {departments.map((dept) => {
                    const checked = editDeptIds.includes(dept.id);
                    return (
                      <label
                        key={dept.id}
                        className="flex items-center gap-2 px-2.5 py-1.5 rounded-lg hover:bg-canvas cursor-pointer text-sm"
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() => {
                            toggleDeptSelection(dept.id, editDeptIds, setEditDeptIds);
                            if (editDeptError) setEditDeptError(undefined);
                          }}
                          className="accent-brand rounded"
                        />
                        <span>{dept.name}</span>
                      </label>
                    );
                  })}
                </div>
                {editDeptError && (
                  <p role="alert" className="text-xs text-rose-600">
                    {editDeptError}
                  </p>
                )}
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setEditingMember(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={savingEdit}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-medium disabled:opacity-60"
                >
                  {savingEdit && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Lưu quyền mới</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal Vô hiệu hóa & Bàn giao tài liệu */}
      {offboardingMember && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setOffboardingMember(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Vô hiệu hóa tài khoản</h3>
              <button
                type="button"
                onClick={() => setOffboardingMember(null)}
                aria-label="Đóng hộp thoại"
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container transition-colors"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-6 space-y-4">
              {offboardError !== null && (
                <ErrorBanner
                  error={offboardError}
                  onDismiss={() => setOffboardError(null)}
                />
              )}

              <p className="text-sm text-ink leading-relaxed">
                Vô hiệu hóa tài khoản <strong>{offboardingMember.fullName}</strong> (
                {offboardingMember.email}) sẽ ngay lập tức:
              </p>
              <ul className="list-disc pl-5 text-xs text-ink-muted space-y-1">
                <li>Đăng xuất và thu hồi toàn bộ phiên đăng nhập đang mở trên mọi thiết bị.</li>
                <li>Gỡ bỏ tất cả quyền truy cập đặc biệt vào tài liệu nội bộ.</li>
                <li>Lưu lại lịch sử thao tác vào Nhật ký Kiểm toán của công ty.</li>
              </ul>

              {(offboardingMember.role === "DOC_OWNER" ||
                offboardingMember.role === "COMPANY_ADMIN" ||
                ownedDocWarningCount !== null) && (
                <div className="space-y-2 pt-1">
                  <label className="block text-xs font-medium text-ink">
                    Bàn giao quyền sở hữu tài liệu cho thành viên khác
                    {ownedDocWarningCount !== null && (
                      <span className="text-rose-600 ml-1">
                        — Bắt buộc ({ownedDocWarningCount} tài liệu)
                      </span>
                    )}
                  </label>
                  <select
                    value={reassignOwnerId}
                    onChange={(e) => setReassignOwnerId(e.target.value)}
                    className="w-full rounded-xl border border-line px-3 py-2 text-sm bg-canvas focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand"
                  >
                    <option value="">-- Không bàn giao (nếu không sở hữu tài liệu) --</option>
                    {reassignmentCandidates.map((candidate) => (
                      <option key={candidate.id} value={candidate.id}>
                        {candidate.fullName} ({ROLE_LABELS[candidate.role]})
                      </option>
                    ))}
                  </select>
                </div>
              )}

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setOffboardingMember(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar transition-colors"
                >
                  Hủy
                </button>
                <button
                  type="button"
                  disabled={offboarding}
                  onClick={handleConfirmOffboard}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-sm font-medium disabled:opacity-60"
                >
                  {offboarding && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Xác nhận vô hiệu hóa</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
