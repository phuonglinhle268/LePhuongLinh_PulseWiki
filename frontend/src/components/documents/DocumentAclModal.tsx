/**
 * Modal Quản lý Quyền truy cập & Chia sẻ tài liệu (document_acl — UC-05 / KAN-165).
 *
 * Cho phép COMPANY_ADMIN hoặc DOC_OWNER cấp/thu hồi quyền Đọc (READ) hoặc Chỉnh sửa (EDIT)
 * tường minh cho từng Thành viên (USER) hoặc Phòng ban (DEPARTMENT).
 */

import { useEffect, useMemo, useState } from "react";
import {
  Building2,
  Loader2,
  Plus,
  Search,
  ShieldCheck,
  Trash2,
  User,
  X,
} from "lucide-react";
import { listShareCandidates, updateDocumentAcl } from "../../api/document.api";
import type {
  AclEntryPayload,
  AclGranteeType,
  AclPermission,
  DocumentAclEntry,
  SecurityLevel,
  ShareCandidate,
} from "../../types/document.types";
import type { Department } from "../../types/org.types";
import { ROLE_LABELS } from "../../utils/format";
import { ErrorBanner } from "../common/ErrorBanner";
import { StatusBadge } from "../common/StatusBadge";

interface DocumentAclModalProps {
  open: boolean;
  documentId: string;
  documentTitle: string;
  securityLevel: SecurityLevel;
  initialEntries: DocumentAclEntry[];
  departments: Department[];
  onClose: () => void;
  onSaved: (updatedEntries: DocumentAclEntry[]) => void;
}

const SECURITY_HINTS: Record<SecurityLevel, string> = {
  PUBLIC_ORG:
    "Tài liệu đang ở mức Toàn công ty (PUBLIC_ORG). Bạn vẫn có thể cấp thêm quyền EDIT cho thành viên hoặc phòng ban cụ thể.",
  DEPARTMENT:
    "Tài liệu giới hạn theo Phòng ban (DEPARTMENT). Dùng danh sách bên dưới để chia sẻ thêm quyền đọc/sửa cho thành viên hoặc phòng ban khác.",
  RESTRICTED:
    "Tài liệu Mật (RESTRICTED): Chỉ chủ sở hữu, Quản trị công ty và các đối tượng được cấp quyền bên dưới mới đọc được.",
};

/** Modal quản lý danh sách chia sẻ document_acl. */
export function DocumentAclModal({
  open,
  documentId,
  documentTitle,
  securityLevel,
  initialEntries,
  departments,
  onClose,
  onSaved,
}: DocumentAclModalProps) {
  const [candidates, setCandidates] = useState<ShareCandidate[]>([]);
  const [loadingCandidates, setLoadingCandidates] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const [entries, setEntries] = useState<AclEntryPayload[]>([]);
  const [granteeType, setGranteeType] = useState<AclGranteeType>("USER");
  const [selectedGranteeId, setSelectedGranteeId] = useState("");
  const [selectedPermission, setSelectedPermission] = useState<AclPermission>("READ");
  const [userSearch, setUserSearch] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setEntries(
      initialEntries.map((e) => ({
        granteeType: e.granteeType,
        granteeId: e.granteeId,
        permission: e.permission,
      }))
    );
    setUserSearch("");
    setSelectedGranteeId("");

    let active = true;
    setLoadingCandidates(true);
    listShareCandidates()
      .then((list) => {
        if (active) setCandidates(list);
      })
      .catch((err) => {
        if (active) setError(err);
      })
      .finally(() => {
        if (active) setLoadingCandidates(false);
      });

    return () => {
      active = false;
    };
  }, [open, initialEntries]);

  const filteredCandidates = useMemo(() => {
    const q = userSearch.trim().toLowerCase();
    if (!q) return candidates;
    return candidates.filter(
      (u) =>
        u.fullName.toLowerCase().includes(q) ||
        u.email.toLowerCase().includes(q)
    );
  }, [candidates, userSearch]);

  if (!open) return null;

  function resolveGranteeLabel(entry: AclEntryPayload): {
    primary: string;
    secondary: string;
  } {
    if (entry.granteeType === "USER") {
      const found = candidates.find((u) => u.id === entry.granteeId);
      if (found) {
        return {
          primary: found.fullName,
          secondary: `${found.email} · ${ROLE_LABELS[found.role]}`,
        };
      }
      return { primary: `Thành viên (${entry.granteeId.slice(0, 8)}…)`, secondary: "USER" };
    }
    const dept = departments.find((d) => d.id === entry.granteeId);
    return {
      primary: dept ? dept.name : `Phòng ban (${entry.granteeId.slice(0, 8)}…)`,
      secondary: "Phòng ban",
    };
  }

  function handleAddEntry() {
    if (!selectedGranteeId) return;
    setEntries((prev) => {
      const existingIdx = prev.findIndex(
        (e) => e.granteeType === granteeType && e.granteeId === selectedGranteeId
      );
      if (existingIdx >= 0) {
        return prev.map((e, idx) =>
          idx === existingIdx ? { ...e, permission: selectedPermission } : e
        );
      }
      return [
        ...prev,
        {
          granteeType,
          granteeId: selectedGranteeId,
          permission: selectedPermission,
        },
      ];
    });
    setSelectedGranteeId("");
  }

  function handleChangePermission(idx: number, permission: AclPermission) {
    setEntries((prev) =>
      prev.map((e, i) => (i === idx ? { ...e, permission } : e))
    );
  }

  function handleRemoveEntry(idx: number) {
    setEntries((prev) => prev.filter((_, i) => i !== idx));
  }

  async function handleSave() {
    setError(null);
    setSaving(true);
    try {
      const saved = await updateDocumentAcl(documentId, entries);
      onSaved(saved);
      onClose();
    } catch (err) {
      setError(err);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-center justify-center p-4"
      onClick={() => !saving && onClose()}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="acl-modal-title"
        className="animate-pop-in w-full max-w-2xl rounded-2xl bg-canvas border border-line shadow-2xl overflow-hidden flex flex-col max-h-[90vh]"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="px-6 py-4 border-b border-line bg-sidebar/50 flex items-start justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            <div className="w-9 h-9 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0">
              <ShieldCheck className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <h2 id="acl-modal-title" className="text-base font-bold text-ink">
                Quản lý Quyền truy cập (ACL)
              </h2>
              <p className="text-xs text-ink-muted truncate mt-0.5">{documentTitle}</p>
            </div>
          </div>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            aria-label="Đóng hộp thoại chia sẻ"
            className="p-1.5 rounded-lg text-ink-muted hover:bg-surface-container"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-6 space-y-5 overflow-y-auto flex-1">
          {error != null && (
            <ErrorBanner error={error} title="Không thể cập nhật quyền chia sẻ" />
          )}

          {/* Ghi chú mức bảo mật hiện tại */}
          <div className="rounded-xl bg-sidebar/70 border border-line px-4 py-3 text-xs text-ink-muted leading-relaxed">
            {SECURITY_HINTS[securityLevel]}
          </div>

          {/* Khu vực thêm đối tượng chia sẻ */}
          <div className="rounded-xl border border-line p-4 space-y-3 bg-canvas">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-semibold text-ink">
                Thêm quyền truy cập mới
              </span>
              <div className="inline-flex rounded-lg bg-sidebar p-0.5 border border-line text-xs">
                <button
                  type="button"
                  onClick={() => {
                    setGranteeType("USER");
                    setSelectedGranteeId("");
                  }}
                  className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md font-medium transition-colors ${
                    granteeType === "USER"
                      ? "bg-canvas text-ink shadow-sm"
                      : "text-ink-muted hover:text-ink"
                  }`}
                >
                  <User className="w-3.5 h-3.5" />
                  <span>Thành viên</span>
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setGranteeType("DEPARTMENT");
                    setSelectedGranteeId("");
                  }}
                  className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md font-medium transition-colors ${
                    granteeType === "DEPARTMENT"
                      ? "bg-canvas text-ink shadow-sm"
                      : "text-ink-muted hover:text-ink"
                  }`}
                >
                  <Building2 className="w-3.5 h-3.5" />
                  <span>Phòng ban</span>
                </button>
              </div>
            </div>

            {granteeType === "USER" && (
              <div className="relative">
                <Search className="w-3.5 h-3.5 text-ink-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                <input
                  type="text"
                  value={userSearch}
                  onChange={(e) => setUserSearch(e.target.value)}
                  placeholder="Tìm nhanh thành viên theo tên hoặc email..."
                  className="w-full pl-8 pr-3 py-1.5 rounded-lg border border-line bg-sidebar/50 text-xs text-ink focus:outline-none focus:border-brand"
                />
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5">
              <div className="sm:col-span-7">
                {granteeType === "USER" ? (
                  <select
                    aria-label="Chọn thành viên"
                    value={selectedGranteeId}
                    onChange={(e) => setSelectedGranteeId(e.target.value)}
                    disabled={loadingCandidates}
                    className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs text-ink focus:outline-none focus:border-brand"
                  >
                    <option value="">
                      {loadingCandidates
                        ? "Đang tải danh sách thành viên..."
                        : "-- Chọn thành viên --"}
                    </option>
                    {filteredCandidates.map((u) => (
                      <option key={u.id} value={u.id}>
                        {u.fullName} ({u.email})
                      </option>
                    ))}
                  </select>
                ) : (
                  <select
                    aria-label="Chọn phòng ban"
                    value={selectedGranteeId}
                    onChange={(e) => setSelectedGranteeId(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs text-ink focus:outline-none focus:border-brand"
                  >
                    <option value="">-- Chọn phòng ban --</option>
                    {departments.map((d) => (
                      <option key={d.id} value={d.id}>
                        {d.name}
                      </option>
                    ))}
                  </select>
                )}
              </div>

              <div className="sm:col-span-3">
                <select
                  aria-label="Chọn mức quyền"
                  value={selectedPermission}
                  onChange={(e) => setSelectedPermission(e.target.value as AclPermission)}
                  className="w-full px-3 py-2 rounded-xl border border-line bg-canvas text-xs text-ink focus:outline-none focus:border-brand"
                >
                  <option value="READ">Chỉ đọc (READ)</option>
                  <option value="EDIT">Chỉnh sửa (EDIT)</option>
                </select>
              </div>

              <div className="sm:col-span-2">
                <button
                  type="button"
                  disabled={!selectedGranteeId}
                  onClick={handleAddEntry}
                  className="w-full h-full inline-flex items-center justify-center gap-1 px-3 py-2 rounded-xl bg-ai text-white text-xs font-semibold hover:brightness-105 disabled:opacity-45 disabled:cursor-not-allowed transition-all"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>Thêm</span>
                </button>
              </div>
            </div>
          </div>

          {/* Danh sách quyền hiện tại */}
          <div className="space-y-2.5">
            <div className="flex items-center justify-between text-xs">
              <span className="font-semibold text-ink">
                Danh sách được chia sẻ ({entries.length})
              </span>
              {entries.length > 0 && (
                <button
                  type="button"
                  onClick={() => setEntries([])}
                  className="text-rose-600 hover:underline font-medium"
                >
                  Thu hồi tất cả
                </button>
              )}
            </div>

            {entries.length === 0 ? (
              <div className="rounded-xl border border-dashed border-line p-5 text-center text-xs text-ink-muted">
                Chưa có quyền chia sẻ tường minh nào. Nhấn &ldquo;Lưu quyền truy cập&rdquo; nếu muốn thu hồi toàn bộ chia sẻ.
              </div>
            ) : (
              <div className="rounded-xl border border-line divide-y divide-line overflow-hidden">
                {entries.map((entry, idx) => {
                  const label = resolveGranteeLabel(entry);
                  return (
                    <div
                      key={`${entry.granteeType}-${entry.granteeId}`}
                      className="px-3.5 py-2.5 flex items-center justify-between gap-3 bg-canvas"
                    >
                      <div className="flex items-center gap-2.5 min-w-0">
                        <div className="w-7 h-7 rounded-lg bg-sidebar text-ink-muted flex items-center justify-center shrink-0">
                          {entry.granteeType === "USER" ? (
                            <User className="w-3.5 h-3.5" />
                          ) : (
                            <Building2 className="w-3.5 h-3.5" />
                          )}
                        </div>
                        <div className="min-w-0">
                          <div className="text-xs font-semibold text-ink truncate">
                            {label.primary}
                          </div>
                          <div className="text-[11px] text-ink-muted truncate">
                            {label.secondary}
                          </div>
                        </div>
                      </div>

                      <div className="flex items-center gap-2 shrink-0">
                        <StatusBadge
                          variant={entry.permission === "EDIT" ? "brand" : "ai"}
                        >
                          {entry.permission}
                        </StatusBadge>
                        <select
                          aria-label={`Quyền của ${label.primary}`}
                          value={entry.permission}
                          onChange={(e) =>
                            handleChangePermission(idx, e.target.value as AclPermission)
                          }
                          className="px-2 py-1 rounded-lg border border-line bg-canvas text-xs text-ink focus:outline-none focus:border-brand"
                        >
                          <option value="READ">READ</option>
                          <option value="EDIT">EDIT</option>
                        </select>
                        <button
                          type="button"
                          onClick={() => handleRemoveEntry(idx)}
                          title="Thu hồi quyền này"
                          className="p-1.5 rounded-lg text-rose-600 hover:bg-rose-50 transition-colors"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>

        {/* Footer */}
        <div className="px-6 py-4 border-t border-line bg-sidebar/40 flex justify-end gap-2.5">
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="px-4 py-2 rounded-xl border border-line bg-canvas text-xs sm:text-sm font-medium text-ink hover:bg-sidebar"
          >
            Hủy
          </button>
          <button
            type="button"
            disabled={saving}
            onClick={() => void handleSave()}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-brand text-white text-xs sm:text-sm font-semibold hover:bg-brand-hover disabled:opacity-50"
          >
            {saving && <Loader2 className="w-4 h-4 animate-spin" />}
            <span>Lưu quyền truy cập</span>
          </button>
        </div>
      </div>
    </div>
  );
}
