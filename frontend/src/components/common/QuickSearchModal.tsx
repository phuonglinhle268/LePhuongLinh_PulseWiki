/**
 * Hộp thoại Tìm nhanh toàn cục (Ctrl+K / Cmd+K) nằm trong Header AppShell.
 * Cho phép nhảy nhanh tới các phòng ban hoặc các mục cài đặt quản trị công ty.
 */

import { useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  Building2,
  FolderKanban,
  Home,
  Search,
  ShieldCheck,
  Users,
  FileClock,
  CreditCard,
  X,
} from "lucide-react";
import type { Department } from "../../types/org.types";
import type { Role } from "../../types/auth.types";

interface QuickSearchModalProps {
  open: boolean;
  onClose: () => void;
  departments: Department[];
  userRole: Role;
}

interface QuickItem {
  id: string;
  label: string;
  subtitle: string;
  category: "Điều hướng" | "Phòng ban";
  path: string;
  icon: "home" | "departments" | "users" | "pii" | "audit" | "billing" | "folder";
}

/** Modal tìm nhanh kích hoạt bằng phím Ctrl+K hoặc bấm thanh tìm kiếm ở Header. */
export function QuickSearchModal({
  open,
  onClose,
  departments,
  userRole,
}: QuickSearchModalProps) {
  const navigate = useNavigate();
  const inputRef = useRef<HTMLInputElement>(null);
  const [query, setQuery] = useState("");

  useEffect(() => {
    if (!open) {
      setQuery("");
      return;
    }
    const timer = setTimeout(() => inputRef.current?.focus(), 20);
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        onClose();
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => {
      clearTimeout(timer);
      window.removeEventListener("keydown", handleKeyDown);
    };
  }, [open, onClose]);

  const items = useMemo<QuickItem[]>(() => {
    const base: QuickItem[] = [
      {
        id: "nav-home",
        label: "Tổng quan Workspace",
        subtitle: "Thông tin không gian làm việc, mã tham gia và trạng thái hoạt động",
        category: "Điều hướng",
        path: "/",
        icon: "home",
      },
    ];

    if (userRole === "COMPANY_ADMIN") {
      base.push(
        {
          id: "nav-admin-depts",
          label: "Quản trị — Phòng ban cố định",
          subtitle: "Thêm, chỉnh sửa hoặc ngừng sử dụng phòng ban của công ty",
          category: "Điều hướng",
          path: "/admin?tab=departments",
          icon: "departments",
        },
        {
          id: "nav-admin-users",
          label: "Quản trị — Thành viên & Vai trò",
          subtitle: "Thêm thành viên, phân quyền truy cập và bàn giao tài liệu",
          category: "Điều hướng",
          path: "/admin?tab=users",
          icon: "users",
        },
        {
          id: "nav-admin-pii",
          label: "Quản trị — Chính sách bảo vệ PII & Rà soát",
          subtitle: "Thiết lập cách xử lý dữ liệu nhạy cảm và kiểm tra thử văn bản",
          category: "Điều hướng",
          path: "/admin?tab=pii",
          icon: "pii",
        },
        {
          id: "nav-admin-audit",
          label: "Quản trị — Nhật ký Kiểm toán",
          subtitle: "Tra cứu lịch sử hoạt động theo hành động và khoảng thời gian",
          category: "Điều hướng",
          path: "/admin?tab=audit",
          icon: "audit",
        },
        {
          id: "nav-admin-billing",
          label: "Quản trị — Gói cước & Hạn mức",
          subtitle: "So sánh các gói lưu trữ và chu kỳ thanh toán",
          category: "Điều hướng",
          path: "/admin?tab=billing",
          icon: "billing",
        }
      );
    } else if (userRole === "DOC_OWNER") {
      base.push(
        {
          id: "nav-owner-pii",
          label: "Chính sách bảo vệ PII & Kiểm tra thử",
          subtitle: "Kiểm tra nhanh dữ liệu nhạy cảm theo chính sách công ty",
          category: "Điều hướng",
          path: "/admin?tab=pii",
          icon: "pii",
        },
        {
          id: "nav-owner-audit",
          label: "Nhật ký Kiểm toán phòng ban",
          subtitle: "Tra cứu lịch sử hoạt động trong phạm vi phòng ban phụ trách",
          category: "Điều hướng",
          path: "/admin?tab=audit",
          icon: "audit",
        }
      );
    }

    for (const dept of departments) {
      base.push({
        id: `dept-${dept.id}`,
        label: dept.name,
        subtitle: dept.description || "Phòng ban trong không gian làm việc",
        category: "Phòng ban",
        path: userRole === "COMPANY_ADMIN" ? "/admin?tab=departments" : "/",
        icon: "folder",
      });
    }

    return base;
  }, [departments, userRole]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return items;
    return items.filter(
      (item) =>
        item.label.toLowerCase().includes(q) ||
        item.subtitle.toLowerCase().includes(q) ||
        item.category.toLowerCase().includes(q)
    );
  }, [items, query]);

  if (!open) return null;

  function renderIcon(icon: QuickItem["icon"]) {
    const cls = "w-4 h-4 text-ink-muted";
    switch (icon) {
      case "home":
        return <Home className={cls} />;
      case "departments":
        return <Building2 className={cls} />;
      case "users":
        return <Users className={cls} />;
      case "pii":
        return <ShieldCheck className="w-4 h-4 text-ai" />;
      case "audit":
        return <FileClock className={cls} />;
      case "billing":
        return <CreditCard className={cls} />;
      default:
        return <FolderKanban className="w-4 h-4 text-brand" />;
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 bg-ink/40 backdrop-blur-[2px] flex items-start justify-center pt-20 px-4"
      onClick={onClose}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Tìm nhanh"
        className="animate-pop-in w-full max-w-xl rounded-[22px] bg-white/95 backdrop-blur-xl border border-white ring-1 ring-ink/[0.08] shadow-[0_24px_64px_-16px_rgba(28,25,23,0.22)] overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div aria-hidden="true" className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai" />
        <div className="flex items-center gap-3 px-4 py-3.5 border-b border-line">
          <Search className="w-4 h-4 text-ink-muted shrink-0" />
          <input
            ref={inputRef}
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Tìm phòng ban, cấu hình bảo mật, nhật ký kiểm toán..."
            className="flex-1 bg-transparent text-sm text-ink placeholder:text-ink-muted focus:outline-none"
          />
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-container transition-colors"
            aria-label="Đóng tìm nhanh"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="max-h-80 overflow-y-auto p-2 space-y-1">
          {filtered.length === 0 ? (
            <div className="py-8 text-center text-sm text-ink-muted">
              Không tìm thấy mục nào phù hợp với &ldquo;{query}&rdquo;.
            </div>
          ) : (
            filtered.map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  navigate(item.path);
                  onClose();
                }}
                className="w-full flex items-center gap-3 px-3 py-2.5 rounded-xl text-left hover:bg-sidebar transition-colors"
              >
                <div className="w-8 h-8 rounded-lg bg-surface-container flex items-center justify-center shrink-0">
                  {renderIcon(item.icon)}
                </div>
                <div className="flex-1 min-w-0">
                  <div className="text-sm font-medium text-ink truncate">{item.label}</div>
                  <div className="text-xs text-ink-muted truncate">{item.subtitle}</div>
                </div>
                <span className="text-[11px] px-2 py-0.5 rounded-md bg-surface-container text-ink-muted shrink-0">
                  {item.category}
                </span>
              </button>
            ))
          )}
        </div>

        <div className="px-4 py-2.5 border-t border-line bg-sidebar text-[11px] text-ink-muted flex items-center justify-between">
          <span>Tìm kiếm tài liệu nội bộ &amp; Hỏi đáp AI sẽ sớm có mặt tại đây</span>
          <span className="font-mono">ESC để đóng</span>
        </div>
      </div>
    </div>
  );
}
