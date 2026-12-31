/**
 * Tab Quản lý Thành viên, Vai trò & Bàn giao khi nghỉ việc dành cho Quản trị Công ty.
 *
 * - Hiển thị lỗi nhập liệu đỏ ngay dưới từng ô khi thêm thành viên (kiểm tra đồng thời tất cả trường).
 * - Hỗ trợ nút Ẩn / Hiện mật khẩu khởi tạo.
 * - Khi vô hiệu hóa Chủ tài liệu (Doc Owner), cho phép chọn thành viên kế nhiệm để bàn giao tài liệu an toàn.
 */

import { useCallback, useEffect, useMemo, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { useSearchParams } from "react-router-dom";
import {
  AlertTriangle,
  Check,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Copy,
  Eye,
  FileSpreadsheet,
  KeyRound,
  Loader2,
  Pencil,
  RefreshCw,
  RotateCcw,
  Search,
  Trash2,
  Upload,
  UserCheck,
  UserPlus,
  UserX,
  X,
  XCircle,
} from "lucide-react";
import {
  approveJoinRequestApi,
  createUserApi,
  deleteJoinRequestApi,
  importUsersCsvApi,
  listDepartmentsApi,
  listJoinRequestsApi,
  listUsersApi,
  offboardUserApi,
  rejectJoinRequestApi,
  rotateJoinCodeApi,
  updateUserApi,
} from "../../api/org.api";
import { ApiError } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type { Role } from "../../types/auth.types";
import type {
  CsvImportResponse,
  Department,
  JoinRequestItem,
  UserMember,
} from "../../types/org.types";
import {
  formatDateTimeVn,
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
import { ToastPortal } from "../../components/common/ToastPortal";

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
  const { user: currentUser, orgSettings, refreshOrgSettings } = useAuth();
  const [searchParams] = useSearchParams();
  const csvInputRef = useRef<HTMLInputElement>(null);

  const [subTab, setSubTab] = useState<"members" | "join_requests" | "join_history">(() =>
    searchParams.get("subtab") === "join_requests" ? "join_requests" : "members"
  );
  const [users, setUsers] = useState<UserMember[]>([]);
  const [departments, setDepartments] = useState<Department[]>([]);
  const [allJoinRequests, setAllJoinRequests] = useState<JoinRequestItem[]>([]);

  // Lọc, tìm kiếm & phân trang cho Lịch sử gia nhập
  const [historySearch, setHistorySearch] = useState("");
  const [historyStatusFilter, setHistoryStatusFilter] = useState<"ALL" | "APPROVED" | "REJECTED">("ALL");
  const [historySort, setHistorySort] = useState<"NEWEST" | "OLDEST">("NEWEST");
  const [historyPage, setHistoryPage] = useState(0);
  const historyPageSize = 10;
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState<unknown>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);
  const [copiedJoinCode, setCopiedJoinCode] = useState(false);
  const [rotatingCode, setRotatingCode] = useState(false);

  // Import CSV modal
  const [csvModalOpen, setCsvModalOpen] = useState(false);
  const [csvFile, setCsvFile] = useState<File | null>(null);
  const [csvPreviewRows, setCsvPreviewRows] = useState<string[][]>([]);
  const [csvDefaultPassword, setCsvDefaultPassword] = useState("");
  const [importingCsv, setImportingCsv] = useState(false);
  const [csvError, setCsvError] = useState<unknown>(null);
  const [csvResult, setCsvResult] = useState<CsvImportResponse | null>(null);

  // Duyệt JOIN_REQUEST modal
  const [approvingRequest, setApprovingRequest] = useState<JoinRequestItem | null>(null);
  const [approveRole, setApproveRole] = useState<Role>("VIEWER");
  const [approveDeptIds, setApproveDeptIds] = useState<string[]>([]);
  const [approving, setApproving] = useState(false);
  const [approveError, setApproveError] = useState<unknown>(null);
  const [rejectingRequest, setRejectingRequest] = useState<JoinRequestItem | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejecting, setRejecting] = useState(false);

  // Modal xem chi tiết thành viên & xem/xóa lịch sử gia nhập
  const [viewingMember, setViewingMember] = useState<UserMember | null>(null);
  const [viewingHistoryItem, setViewingHistoryItem] = useState<JoinRequestItem | null>(null);
  const [deletingHistoryItem, setDeletingHistoryItem] = useState<JoinRequestItem | null>(null);
  const [deletingHistory, setDeletingHistory] = useState(false);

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
      const [userList, deptList, joinReqList] = await Promise.all([
        listUsersApi(),
        listDepartmentsApi(),
        listJoinRequestsApi(),
      ]);
      setUsers(userList);
      setDepartments(deptList);
      setAllJoinRequests(joinReqList);
    } catch (err) {
      setPageError(err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  useEffect(() => {
    if (searchParams.get("subtab") === "join_requests") {
      setSubTab("join_requests");
    }
  }, [searchParams]);

  useEffect(() => {
    if (!actionSuccess) return;
    const timer = window.setTimeout(() => setActionSuccess(null), 5000);
    return () => window.clearTimeout(timer);
  }, [actionSuccess]);

  const pendingJoinRequests = useMemo(
    () => allJoinRequests.filter((r) => r.status === "PENDING"),
    [allJoinRequests]
  );

  const processedJoinHistory = useMemo(() => {
    const q = historySearch.trim().toLowerCase();
    const filtered = allJoinRequests.filter((r) => {
      if (r.status === "PENDING") return false;
      if (historyStatusFilter !== "ALL" && r.status !== historyStatusFilter) return false;
      if (q) {
        const hay = `${r.fullName} ${r.email} ${r.note ?? ""} ${r.rejectReason ?? ""}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
    return [...filtered].sort((a, b) => {
      const ta = new Date(a.reviewedAt ?? a.createdAt).getTime();
      const tb = new Date(b.reviewedAt ?? b.createdAt).getTime();
      return historySort === "OLDEST" ? ta - tb : tb - ta;
    });
  }, [allJoinRequests, historySearch, historyStatusFilter, historySort]);

  const historyTotalPages = Math.max(1, Math.ceil(processedJoinHistory.length / historyPageSize));
  const pagedJoinHistory = useMemo(() => {
    const safePage = Math.min(historyPage, historyTotalPages - 1);
    const start = safePage * historyPageSize;
    return processedJoinHistory.slice(start, start + historyPageSize);
  }, [processedJoinHistory, historyPage, historyTotalPages]);

  const deptNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const d of departments) {
      map.set(d.id, d.name);
    }
    return map;
  }, [departments]);

  const sortedUsers = useMemo(() => {
    return [...users].sort((a, b) => {
      const aSelf = currentUser?.id === a.id ? 0 : 1;
      const bSelf = currentUser?.id === b.id ? 0 : 1;
      if (aSelf !== bSelf) return aSelf - bSelf;
      return new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime();
    });
  }, [users, currentUser?.id]);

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
    setOwnedDocWarningCount(
      member.ownedDocumentCount && member.ownedDocumentCount > 0
        ? member.ownedDocumentCount
        : null
    );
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
      const res = await offboardUserApi(
        offboardingMember.id,
        reassignOwnerId || undefined
      );
      setActionSuccess(res.message);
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

  async function handleCopyJoinCode() {
    if (!orgSettings?.joinCode) return;
    try {
      await navigator.clipboard.writeText(orgSettings.joinCode);
      setCopiedJoinCode(true);
      window.setTimeout(() => setCopiedJoinCode(false), 2000);
    } catch {
      // Ignore clipboard permission errors
    }
  }

  async function handleRotateJoinCode() {
    setRotatingCode(true);
    setPageError(null);
    try {
      await rotateJoinCodeApi();
      await refreshOrgSettings();
      setActionSuccess("Đã tạo mã mời công ty mới.");
    } catch (err) {
      setPageError(err);
    } finally {
      setRotatingCode(false);
    }
  }

  function openCsvModal() {
    setCsvFile(null);
    setCsvPreviewRows([]);
    setCsvDefaultPassword("");
    setCsvError(null);
    setCsvResult(null);
    setCsvModalOpen(true);
  }

  async function handleCsvFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    setCsvFile(file);
    setCsvResult(null);
    setCsvError(null);
    try {
      const text = await file.text();
      const lines = text
        .replace(/^\uFEFF/, "")
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter((l) => l.length > 0)
        .slice(0, 21);
      setCsvPreviewRows(lines.map((line) => line.split(",").map((c) => c.trim())));
    } catch {
      setCsvPreviewRows([]);
    }
  }

  async function handleSubmitCsvImport() {
    if (!csvFile) return;
    setImportingCsv(true);
    setCsvError(null);
    try {
      const res = await importUsersCsvApi(csvFile, csvDefaultPassword || undefined);
      setCsvResult(res);
      if (res.successCount > 0) {
        await loadData();
      }
    } catch (err) {
      setCsvError(err);
    } finally {
      setImportingCsv(false);
    }
  }

  function openApproveModal(req: JoinRequestItem) {
    setApprovingRequest(req);
    setApproveRole("VIEWER");
    setApproveDeptIds(departments.length > 0 ? [departments[0].id] : []);
    setApproveError(null);
  }

  async function handleConfirmApproveJoin(event: FormEvent) {
    event.preventDefault();
    if (!approvingRequest) return;
    if (approveDeptIds.length === 0) {
      setApproveError(new Error("Phải chọn ít nhất 1 phòng ban."));
      return;
    }
    setApproving(true);
    setApproveError(null);
    try {
      const created = await approveJoinRequestApi(approvingRequest.id, {
        role: approveRole,
        departmentIds: approveDeptIds,
      });
      setActionSuccess(`Đã duyệt "${created.fullName}" vào công ty (${ROLE_LABELS[created.role]}).`);
      setApprovingRequest(null);
      await loadData();
    } catch (err) {
      setApproveError(err);
    } finally {
      setApproving(false);
    }
  }

  async function handleConfirmRejectJoin() {
    if (!rejectingRequest) return;
    setRejecting(true);
    setPageError(null);
    try {
      await rejectJoinRequestApi(rejectingRequest.id, rejectReason);
      setActionSuccess(`Đã từ chối yêu cầu gia nhập của "${rejectingRequest.fullName}".`);
      setRejectingRequest(null);
      setRejectReason("");
      await loadData();
    } catch (err) {
      setPageError(err);
    } finally {
      setRejecting(false);
    }
  }

  async function handleConfirmDeleteHistory() {
    if (!deletingHistoryItem) return;
    setDeletingHistory(true);
    setPageError(null);
    try {
      await deleteJoinRequestApi(deletingHistoryItem.id);
      setActionSuccess(`Đã xóa bản ghi lịch sử của "${deletingHistoryItem.fullName}".`);
      setDeletingHistoryItem(null);
      await loadData();
    } catch (err) {
      setPageError(err);
    } finally {
      setDeletingHistory(false);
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
      {/* Thanh tiêu đề & các nút thao tác */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-ink">Thành viên &amp; Vai trò</h2>
          <p className="text-xs text-ink-muted mt-0.5">
            Quản lý nhân sự, Import CSV hàng loạt, duyệt yêu cầu gia nhập và bàn giao tài liệu khi nghỉ việc.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={openCsvModal}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl border border-line bg-canvas hover:bg-sidebar text-ink text-xs sm:text-sm font-medium transition-colors"
          >
            <FileSpreadsheet className="w-4 h-4 text-ai" />
            <span>Import CSV</span>
          </button>

          <button
            type="button"
            onClick={openCreateModal}
            className="btn-editorial-primary inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white text-xs sm:text-sm font-semibold shadow-md shadow-brand/20 transition-all"
          >
            <UserPlus className="w-4 h-4" />
            <span>Thêm thành viên</span>
          </button>
        </div>
      </div>

      {/* Thanh Mã mời công ty + Sub-tab chuyển đổi */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 rounded-2xl border border-line/80 bg-sidebar/60 px-4 py-3">
        <div className="inline-flex items-center gap-1 p-1 rounded-xl bg-canvas border border-line self-start">
          <button
            type="button"
            onClick={() => setSubTab("members")}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
              subTab === "members"
                ? "bg-brand text-white"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            Nhân sự ({users.length})
          </button>
          <button
            type="button"
            onClick={() => setSubTab("join_requests")}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
              subTab === "join_requests"
                ? "bg-brand text-white"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            <span>Chờ duyệt</span>
            {pendingJoinRequests.length > 0 && (
              <span
                className={`px-1.5 py-0.2 rounded-full text-[10px] font-bold ${
                  subTab === "join_requests"
                    ? "bg-white text-brand"
                    : "bg-brand text-white"
                }`}
              >
                {pendingJoinRequests.length}
              </span>
            )}
          </button>
          <button
            type="button"
            onClick={() => setSubTab("join_history")}
            className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
              subTab === "join_history"
                ? "bg-brand text-white"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            Lịch sử gia nhập
          </button>
        </div>

        {orgSettings?.joinCode && (
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="inline-flex items-center gap-1 text-ink-muted">
              <KeyRound className="w-3.5 h-3.5 text-brand" />
              <span>Mã mời công ty:</span>
            </span>
            <button
              type="button"
              onClick={() => void handleCopyJoinCode()}
              title="Bấm để sao chép mã mời công ty"
              className="inline-flex items-center gap-2 px-2.5 py-1 rounded-lg bg-canvas border border-line hover:border-brand/50 hover:bg-brand-soft/30 font-mono font-bold text-ink transition-colors"
            >
              <span>{orgSettings.joinCode}</span>
              {copiedJoinCode ? (
                <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
              ) : (
                <Copy className="w-3.5 h-3.5 text-ink-muted shrink-0" />
              )}
            </button>
            <button
              type="button"
              disabled={rotatingCode}
              onClick={() => void handleRotateJoinCode()}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-line bg-canvas hover:bg-sidebar text-ink font-medium disabled:opacity-50"
            >
              <RefreshCw className={`w-3 h-3 ${rotatingCode ? "animate-spin" : ""}`} />
              <span>Tạo mã mới</span>
            </button>
          </div>
        )}
      </div>

      {actionSuccess && (
        <ToastPortal>
          <div
            role="status"
            className="pointer-events-auto animate-slide-in-right rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900 shadow-lg flex items-center justify-between gap-3"
          >
            <div className="flex items-center gap-2 min-w-0">
              <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
              <span className="font-medium leading-snug">{actionSuccess}</span>
            </div>
            <button
              type="button"
              onClick={() => setActionSuccess(null)}
              className="text-emerald-700 hover:text-emerald-900 p-0.5 rounded shrink-0"
              aria-label="Đóng thông báo"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </ToastPortal>
      )}

      {pageError !== null && (
        <ErrorBanner error={pageError} onDismiss={() => setPageError(null)} />
      )}

      {/* Bảng thành viên, Chờ duyệt hoặc Lịch sử gia nhập */}
      {loading ? (
        <LoadingState message="Đang tải danh sách thành viên..." />
      ) : subTab === "join_requests" ? (
        pendingJoinRequests.length === 0 ? (
          <EmptyState
            title="Chưa có yêu cầu gia nhập nào"
            description="Chia sẻ mã mời công ty để nhân viên mới có thể gia nhập."
          />
        ) : (
          <div className="rounded-2xl border border-line/80 overflow-hidden bg-white/95 shadow-sm">
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-sidebar border-b border-line text-xs uppercase text-ink-muted">
                  <tr>
                    <th className="px-4 py-3 font-semibold">Ứng viên</th>
                    <th className="px-4 py-3 font-semibold">Ghi chú</th>
                    <th className="px-4 py-3 font-semibold">Trạng thái</th>
                    <th className="px-4 py-3 font-semibold">Ngày gửi</th>
                    <th className="px-4 py-3 font-semibold text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {pendingJoinRequests.map((req) => (
                    <tr key={req.id} className="hover:bg-sidebar/40">
                      <td className="px-4 py-3.5">
                        <div className="font-medium text-ink">{req.fullName}</div>
                        <div className="text-xs text-ink-muted">{req.email}</div>
                      </td>
                      <td className="px-4 py-3.5 text-xs text-ink-muted max-w-xs truncate">
                        {req.note || "—"}
                      </td>
                      <td className="px-4 py-3.5 whitespace-nowrap">
                        <StatusBadge variant="warning">Chờ duyệt</StatusBadge>
                      </td>
                      <td className="px-4 py-3.5 text-xs text-ink-muted whitespace-nowrap">
                        {formatDateVn(req.createdAt)}
                      </td>
                      <td className="px-4 py-3.5 text-right whitespace-nowrap">
                        <div className="inline-flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => openApproveModal(req)}
                            className="px-3 py-1.5 rounded-lg bg-brand text-white text-xs font-semibold hover:bg-brand-hover"
                          >
                            Duyệt
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setRejectReason("");
                              setRejectingRequest(req);
                            }}
                            className="px-3 py-1.5 rounded-lg border border-rose-200 bg-rose-50 text-rose-700 text-xs font-medium hover:bg-rose-100"
                          >
                            Từ chối
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )
      ) : subTab === "join_history" ? (
        <div className="space-y-4">
          <div className="rounded-2xl border border-line/80 bg-white/90 p-4 space-y-3 shadow-sm">
            <div className="grid grid-cols-1 md:grid-cols-12 gap-3">
              <div className="md:col-span-6 relative">
                <Search className="w-4 h-4 text-ink-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                <input
                  type="text"
                  value={historySearch}
                  onChange={(e) => {
                    setHistorySearch(e.target.value);
                    setHistoryPage(0);
                  }}
                  placeholder="Tìm kiếm theo tên, email, ghi chú hoặc lý do từ chối..."
                  className="w-full pl-9 pr-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink focus:outline-none focus:border-brand"
                />
              </div>
              <div className="md:col-span-3">
                <select
                  aria-label="Lọc trạng thái lịch sử gia nhập"
                  value={historyStatusFilter}
                  onChange={(e) => {
                    setHistoryStatusFilter(e.target.value as "ALL" | "APPROVED" | "REJECTED");
                    setHistoryPage(0);
                  }}
                  className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink"
                >
                  <option value="ALL">Tất cả lịch sử</option>
                  <option value="APPROVED">Đã duyệt</option>
                  <option value="REJECTED">Đã từ chối</option>
                </select>
              </div>
              <div className="md:col-span-3">
                <select
                  aria-label="Sắp xếp lịch sử gia nhập"
                  value={historySort}
                  onChange={(e) => {
                    setHistorySort(e.target.value as "NEWEST" | "OLDEST");
                    setHistoryPage(0);
                  }}
                  className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm text-ink"
                >
                  <option value="NEWEST">Mới nhất trước</option>
                  <option value="OLDEST">Cũ nhất trước</option>
                </select>
              </div>
            </div>
            <div className="flex items-center justify-between text-xs text-ink-muted">
              <span>
                Hiển thị <strong className="text-ink">{processedJoinHistory.length}</strong> bản ghi lịch sử
              </span>
              {(historySearch.trim() !== "" || historyStatusFilter !== "ALL" || historySort !== "NEWEST") && (
                <button
                  type="button"
                  onClick={() => {
                    setHistorySearch("");
                    setHistoryStatusFilter("ALL");
                    setHistorySort("NEWEST");
                    setHistoryPage(0);
                  }}
                  className="inline-flex items-center gap-1 text-brand font-semibold hover:underline"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Xóa lọc</span>
                </button>
              )}
            </div>
          </div>

          {pagedJoinHistory.length === 0 ? (
            <EmptyState
              title="Chưa có dữ liệu lịch sử phù hợp"
              description="Các yêu cầu đã duyệt hoặc đã từ chối sẽ được lưu tại đây để quản trị viên tra cứu."
            />
          ) : (
            <div className="rounded-2xl border border-line/80 overflow-hidden bg-white/95 shadow-sm">
              <div className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-sidebar border-b border-line text-xs uppercase text-ink-muted">
                    <tr>
                      <th className="px-4 py-3 font-semibold">Ứng viên</th>
                      <th className="px-4 py-3 font-semibold">Trạng thái</th>
                      <th className="px-4 py-3 font-semibold">Ghi chú / Lý do từ chối</th>
                      <th className="px-4 py-3 font-semibold">Ngày xử lý</th>
                      <th className="px-4 py-3 font-semibold text-right">Thao tác</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-line">
                    {pagedJoinHistory.map((req) => (
                      <tr
                        key={req.id}
                        className="hover:bg-brand-soft/30 hover:shadow-[inset_3px_0_0_0_#C85A3F] transition-colors"
                      >
                        <td className="px-4 py-3.5">
                          <button
                            type="button"
                            onClick={() => setViewingHistoryItem(req)}
                            className="font-medium text-ink hover:text-brand hover:underline text-left"
                          >
                            {req.fullName}
                          </button>
                          <div className="text-xs text-ink-muted">{req.email}</div>
                        </td>
                        <td className="px-4 py-3.5 whitespace-nowrap">
                          <StatusBadge variant={req.status === "APPROVED" ? "success" : "danger"}>
                            {req.status === "APPROVED" ? "Đã duyệt" : "Từ chối"}
                          </StatusBadge>
                        </td>
                        <td className="px-4 py-3.5 text-xs space-y-1 max-w-sm">
                          {req.note && <div className="text-ink-muted">Ghi chú: {req.note}</div>}
                          {req.rejectReason && (
                            <div className="text-rose-700 font-medium">
                              Lý do từ chối: {req.rejectReason}
                            </div>
                          )}
                          {!req.note && !req.rejectReason && <span className="text-ink-muted">—</span>}
                        </td>
                        <td className="px-4 py-3.5 text-xs text-ink-muted whitespace-nowrap">
                          {formatDateVn(req.reviewedAt ?? req.createdAt)}
                        </td>
                        <td className="px-4 py-3.5 text-right whitespace-nowrap">
                          <div className="inline-flex items-center gap-1.5">
                            <button
                              type="button"
                              onClick={() => setViewingHistoryItem(req)}
                              title="Xem chi tiết"
                              className="p-1.5 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
                            >
                              <Eye className="w-4 h-4" />
                            </button>
                            <button
                              type="button"
                              onClick={() => setDeletingHistoryItem(req)}
                              title="Xóa bản ghi lịch sử"
                              className="p-1.5 rounded-lg text-ink-muted hover:text-rose-700 hover:bg-rose-50 transition-colors"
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

              {historyTotalPages > 1 && (
                <div className="px-4 py-3 border-t border-line bg-sidebar/40 flex items-center justify-between text-xs text-ink-muted">
                  <span>
                    Trang <strong className="text-ink">{historyPage + 1}</strong> / {historyTotalPages}
                  </span>
                  <div className="flex items-center gap-1.5">
                    <button
                      type="button"
                      disabled={historyPage === 0}
                      onClick={() => setHistoryPage((p) => Math.max(0, p - 1))}
                      className="p-1.5 rounded-lg border border-line bg-canvas disabled:opacity-40"
                      aria-label="Trang trước"
                    >
                      <ChevronLeft className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      disabled={historyPage + 1 >= historyTotalPages}
                      onClick={() => setHistoryPage((p) => Math.min(historyTotalPages - 1, p + 1))}
                      className="p-1.5 rounded-lg border border-line bg-canvas disabled:opacity-40"
                      aria-label="Trang sau"
                    >
                      <ChevronRight className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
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
                {sortedUsers.map((member) => {
                  const isSelf = currentUser?.id === member.id;
                  return (
                    <tr
                      key={member.id}
                      className="hover:bg-brand-soft/35 hover:shadow-[inset_3px_0_0_0_#C85A3F] transition-colors"
                    >
                      <td className="px-4 py-3.5">
                        <div className="font-medium text-ink flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => setViewingMember(member)}
                            className="hover:text-brand hover:underline text-left"
                          >
                            {member.fullName}
                          </button>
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

      {/* Toàn bộ Modal gắn qua Portal trực tiếp vào document.body để luôn căn giữa màn hình hiện tại */}
      {typeof document !== "undefined" &&
        createPortal(
          <>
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
                  disabled={editingMember.id === currentUser?.id}
                  onChange={(e) => setEditRole(e.target.value as Role)}
                  className="w-full rounded-xl border border-line px-3 py-2 text-sm bg-canvas focus:outline-none focus:ring-2 focus:ring-brand/20 focus:border-brand disabled:bg-sidebar disabled:text-ink-muted disabled:cursor-not-allowed"
                >
                  {ASSIGNABLE_ROLES.map((role) => (
                    <option key={role} value={role}>
                      {ROLE_LABELS[role]}
                    </option>
                  ))}
                </select>
                {editingMember.id === currentUser?.id && (
                  <p className="text-[11px] text-ink-muted">
                    Không thể tự thay đổi vai trò của chính mình.
                  </p>
                )}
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

      {/* Modal Import CSV Nhân sự */}
      {csvModalOpen && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => !importingCsv && setCsvModalOpen(false)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-2xl rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden flex flex-col max-h-[90vh]"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <FileSpreadsheet className="w-5 h-5 text-ai" />
                <div>
                  <h3 className="text-base font-semibold text-ink">Import danh sách nhân sự (CSV)</h3>
                  <p className="text-xs text-ink-muted">
                    Định dạng cột: <code>fullName,email,role,departmentName</code>
                  </p>
                </div>
              </div>
              <button
                type="button"
                disabled={importingCsv}
                onClick={() => setCsvModalOpen(false)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-6 space-y-4 overflow-y-auto flex-1">
              {csvError !== null && (
                <ErrorBanner error={csvError} onDismiss={() => setCsvError(null)} />
              )}

              <div className="flex flex-wrap items-center gap-3">
                <input
                  ref={csvInputRef}
                  type="file"
                  accept=".csv,text/csv"
                  onChange={(e) => void handleCsvFileChange(e)}
                  className="hidden"
                />
                <button
                  type="button"
                  onClick={() => csvInputRef.current?.click()}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl border border-line bg-sidebar hover:bg-surface-container text-xs font-semibold text-ink"
                >
                  <Upload className="w-4 h-4 text-brand" />
                  <span>{csvFile ? csvFile.name : "Chọn tệp .csv"}</span>
                </button>

                <input
                  type="password"
                  value={csvDefaultPassword}
                  onChange={(e) => setCsvDefaultPassword(e.target.value)}
                  placeholder="Mật khẩu mặc định (tùy chọn, >= 8 ký tự)"
                  className="flex-1 min-w-[220px] px-3 py-2 rounded-xl border border-line bg-canvas text-xs text-ink"
                />
              </div>

              {csvPreviewRows.length > 0 && !csvResult && (
                <div className="space-y-1.5">
                  <div className="text-xs font-semibold text-ink">
                    Xem trước nội dung tệp ({csvPreviewRows.length} dòng đầu)
                  </div>
                  <div className="overflow-x-auto rounded-xl border border-line max-h-52">
                    <table className="w-full text-xs text-left">
                      <tbody className="divide-y divide-line">
                        {csvPreviewRows.map((cols, idx) => (
                          <tr key={idx} className={idx === 0 ? "bg-sidebar font-semibold" : "bg-canvas"}>
                            {cols.map((cell, cIdx) => (
                              <td key={cIdx} className="px-3 py-1.5 whitespace-nowrap">
                                {cell}
                              </td>
                            ))}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}

              {csvResult && (
                <div className="space-y-3">
                  <div className="flex flex-wrap items-center gap-3 text-xs">
                    <StatusBadge variant="neutral">Tổng: {csvResult.totalRows}</StatusBadge>
                    <StatusBadge variant="success">Thành công: {csvResult.successCount}</StatusBadge>
                    <StatusBadge variant={csvResult.failedCount > 0 ? "danger" : "neutral"}>
                      Thất bại: {csvResult.failedCount}
                    </StatusBadge>
                  </div>
                  <div className="rounded-xl border border-line divide-y divide-line max-h-60 overflow-y-auto">
                    {csvResult.results.map((r) => (
                      <div key={`${r.rowNumber}-${r.email}`} className="px-3.5 py-2 flex items-center justify-between gap-2 text-xs">
                        <div className="flex items-center gap-2 min-w-0">
                          {r.success ? (
                            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                          ) : (
                            <XCircle className="w-4 h-4 text-rose-600 shrink-0" />
                          )}
                          <span className="font-mono text-ink-muted">Dòng {r.rowNumber}</span>
                          <span className="font-medium text-ink truncate">{r.email || "—"}</span>
                        </div>
                        <span className={r.success ? "text-emerald-700" : "text-rose-700"}>
                          {r.message}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>

            <div className="px-6 py-4 border-t border-line bg-sidebar/40 flex justify-end gap-2">
              <button
                type="button"
                disabled={importingCsv}
                onClick={() => setCsvModalOpen(false)}
                className="px-4 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm font-medium text-ink hover:bg-sidebar"
              >
                Đóng
              </button>
              <button
                type="button"
                disabled={!csvFile || importingCsv}
                onClick={() => void handleSubmitCsvImport()}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-xs sm:text-sm font-semibold disabled:opacity-50"
              >
                {importingCsv && <Loader2 className="w-4 h-4 animate-spin" />}
                <span>Thực hiện Import</span>
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Modal Duyệt Yêu cầu gia nhập */}
      {approvingRequest && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => !approving && setApprovingRequest(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Duyệt yêu cầu gia nhập</h3>
              <button
                type="button"
                disabled={approving}
                onClick={() => setApprovingRequest(null)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleConfirmApproveJoin} className="p-6 space-y-4">
              {approveError !== null && (
                <ErrorBanner error={approveError} onDismiss={() => setApproveError(null)} />
              )}

              <div className="text-xs text-ink-muted">
                Ứng viên: <strong className="text-ink">{approvingRequest.fullName}</strong> ({approvingRequest.email})
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-ink">Vai trò được cấp</label>
                <select
                  value={approveRole}
                  onChange={(e) => setApproveRole(e.target.value as Role)}
                  className="w-full rounded-xl border border-line px-3 py-2 text-sm bg-canvas"
                >
                  {ASSIGNABLE_ROLES.map((r) => (
                    <option key={r} value={r}>
                      {ROLE_LABELS[r]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-ink">Phòng ban trực thuộc</label>
                <div className="space-y-1.5 max-h-40 overflow-y-auto rounded-xl border border-line p-2.5">
                  {departments.map((d) => (
                    <label key={d.id} className="flex items-center gap-2 text-xs text-ink cursor-pointer">
                      <input
                        type="checkbox"
                        checked={approveDeptIds.includes(d.id)}
                        onChange={() => toggleDeptSelection(d.id, approveDeptIds, setApproveDeptIds)}
                        className="rounded border-line accent-brand"
                      />
                      <span>{d.name}</span>
                    </label>
                  ))}
                </div>
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  disabled={approving}
                  onClick={() => setApprovingRequest(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={approving}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand hover:bg-brand-hover text-white text-sm font-semibold disabled:opacity-60"
                >
                  {approving && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Xác nhận duyệt</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal Xác nhận Từ chối Yêu cầu gia nhập */}
      {rejectingRequest && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => !rejecting && setRejectingRequest(null)}
        >
          <div
            role="alertdialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Xác nhận từ chối yêu cầu?</h3>
              <button
                type="button"
                disabled={rejecting}
                onClick={() => setRejectingRequest(null)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-6 space-y-4">
              <p className="text-sm text-ink leading-relaxed">
                Bạn có chắc chắn muốn từ chối yêu cầu gia nhập của{" "}
                <strong>{rejectingRequest.fullName}</strong> ({rejectingRequest.email})?
              </p>
              <div className="space-y-1.5">
                <label htmlFor="reject-join-reason" className="block text-xs font-medium text-ink">
                  Lý do từ chối <span className="text-ink-muted font-normal">(tùy chọn)</span>
                </label>
                <textarea
                  id="reject-join-reason"
                  rows={3}
                  maxLength={500}
                  value={rejectReason}
                  onChange={(e) => setRejectReason(e.target.value)}
                  placeholder="Nhập lý do từ chối để lưu vào lịch sử..."
                  className="w-full rounded-xl border border-line bg-canvas px-3 py-2 text-xs sm:text-sm text-ink focus:outline-none focus:border-brand"
                />
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  disabled={rejecting}
                  onClick={() => setRejectingRequest(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar"
                >
                  Hủy
                </button>
                  <button
                  type="button"
                  disabled={rejecting}
                  onClick={() => void handleConfirmRejectJoin()}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-sm font-semibold disabled:opacity-60"
                >
                  {rejecting && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Xác nhận từ chối</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal Xem chi tiết Thành viên */}
      {viewingMember && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setViewingMember(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Thông tin thành viên</h3>
              <button
                type="button"
                onClick={() => setViewingMember(null)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-6 space-y-3 text-sm">
              <div>
                <div className="text-xs text-ink-muted">Họ và tên</div>
                <div className="font-semibold text-ink mt-0.5">{viewingMember.fullName}</div>
              </div>
              <div>
                <div className="text-xs text-ink-muted">Email</div>
                <div className="text-ink mt-0.5">{viewingMember.email}</div>
              </div>
              <div className="grid grid-cols-2 gap-3 pt-1">
                <div>
                  <div className="text-xs text-ink-muted">Vai trò</div>
                  <div className="mt-1">
                    <StatusBadge variant="brand">{ROLE_LABELS[viewingMember.role]}</StatusBadge>
                  </div>
                </div>
                <div>
                  <div className="text-xs text-ink-muted">Trạng thái</div>
                  <div className="mt-1">
                    <StatusBadge variant={viewingMember.status === "ACTIVE" ? "success" : "danger"}>
                      {USER_STATUS_LABELS[viewingMember.status]}
                    </StatusBadge>
                  </div>
                </div>
              </div>
              <div>
                <div className="text-xs text-ink-muted">Phòng ban trực thuộc</div>
                <div className="flex flex-wrap gap-1 mt-1">
                  {viewingMember.departmentIds.length === 0 ? (
                    <span className="text-xs text-ink-muted">Chưa gán</span>
                  ) : (
                    viewingMember.departmentIds.map((deptId) => (
                      <span key={deptId} className="px-2 py-0.5 rounded-md text-xs bg-surface-container text-ink">
                        {deptNameById.get(deptId) ?? "Phòng ban"}
                      </span>
                    ))
                  )}
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3 pt-1 text-xs">
                <div>
                  <div className="text-ink-muted">Tài liệu đang sở hữu</div>
                  <div className="font-semibold text-ink mt-0.5">
                    {viewingMember.ownedDocumentCount ?? 0} tài liệu
                  </div>
                </div>
                <div>
                  <div className="text-ink-muted">Ngày tham gia</div>
                  <div className="font-medium text-ink mt-0.5">
                    {formatDateTimeVn(viewingMember.createdAt)}
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal Xem chi tiết Lịch sử Yêu cầu gia nhập */}
      {viewingHistoryItem && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => setViewingHistoryItem(null)}
        >
          <div
            role="dialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Chi tiết yêu cầu gia nhập</h3>
              <button
                type="button"
                onClick={() => setViewingHistoryItem(null)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-6 space-y-3 text-sm">
              <div>
                <div className="text-xs text-ink-muted">Ứng viên</div>
                <div className="font-semibold text-ink mt-0.5">{viewingHistoryItem.fullName}</div>
                <div className="text-xs text-ink-muted">{viewingHistoryItem.email}</div>
              </div>
              <div>
                <div className="text-xs text-ink-muted">Trạng thái</div>
                <div className="mt-1">
                  <StatusBadge variant={viewingHistoryItem.status === "APPROVED" ? "success" : "danger"}>
                    {viewingHistoryItem.status === "APPROVED" ? "Đã duyệt" : "Đã từ chối"}
                  </StatusBadge>
                </div>
              </div>
              <div>
                <div className="text-xs text-ink-muted">Ghi chú ứng viên</div>
                <div className="text-xs text-ink mt-0.5">{viewingHistoryItem.note || "—"}</div>
              </div>
              {viewingHistoryItem.rejectReason && (
                <div>
                  <div className="text-xs text-ink-muted">Lý do từ chối</div>
                  <div className="text-xs text-rose-700 font-medium mt-0.5">
                    {viewingHistoryItem.rejectReason}
                  </div>
                </div>
              )}
              <div className="grid grid-cols-2 gap-3 pt-1 text-xs">
                <div>
                  <div className="text-ink-muted">Ngày gửi</div>
                  <div className="text-ink mt-0.5">{formatDateTimeVn(viewingHistoryItem.createdAt)}</div>
                </div>
                <div>
                  <div className="text-ink-muted">Ngày xử lý</div>
                  <div className="text-ink mt-0.5">{formatDateTimeVn(viewingHistoryItem.reviewedAt)}</div>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal Xác nhận Xóa Lịch sử Yêu cầu gia nhập */}
      {deletingHistoryItem && (
        <div
          className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
          onClick={() => !deletingHistory && setDeletingHistoryItem(null)}
        >
          <div
            role="alertdialog"
            aria-modal="true"
            className="animate-pop-in w-full max-w-md rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-2xl overflow-hidden"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="px-6 py-4 border-b border-line flex items-center justify-between">
              <h3 className="text-base font-semibold text-ink">Xác nhận xóa lịch sử?</h3>
              <button
                type="button"
                disabled={deletingHistory}
                onClick={() => setDeletingHistoryItem(null)}
                className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="p-6 space-y-4">
              <p className="text-sm text-ink leading-relaxed">
                Bạn có chắc chắn muốn xóa bản ghi lịch sử yêu cầu gia nhập của{" "}
                <strong>{deletingHistoryItem.fullName}</strong>?
              </p>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  disabled={deletingHistory}
                  onClick={() => setDeletingHistoryItem(null)}
                  className="px-4 py-2 rounded-xl border border-line text-sm font-medium text-ink hover:bg-sidebar"
                >
                  Hủy
                </button>
                <button
                  type="button"
                  disabled={deletingHistory}
                  onClick={() => void handleConfirmDeleteHistory()}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-sm font-semibold disabled:opacity-60"
                >
                  {deletingHistory && <Loader2 className="w-4 h-4 animate-spin" />}
                  <span>Xác nhận xóa</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
          </>,
          document.body
        )}
    </div>
  );
}
