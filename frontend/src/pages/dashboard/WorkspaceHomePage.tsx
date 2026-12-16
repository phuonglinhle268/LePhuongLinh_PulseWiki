/**
 * Trang Tổng quan Workspace sau khi đăng nhập thành công.
 * Đồng nhất hoàn toàn ngôn ngữ thị giác với màn hình Đăng nhập & Đăng ký:
 * - Ít card hơn, khoảng thở rộng rãi hơn (gộp chỉ số vào dải thống kê liền mạch).
 * - Tích hợp hình minh họa chòm sao Mạng Tri thức AI trên nền Hero chuyển sắc ấm.
 * - Giữ nguyên 100% logic tải dữ liệu và phân quyền hiện có.
 */

import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import {
  ArrowRight,
  Building2,
  Check,
  CheckCircle2,
  Copy,
  CreditCard,
  FileClock,
  FolderKanban,
  ShieldCheck,
  Users,
  Wifi,
} from "lucide-react";
import { fetchHealth } from "../../api/client";
import { useAuth } from "../../hooks/useAuth";
import type { HealthStatus } from "../../types/common.types";
import type { WorkspaceSummary } from "../../types/auth.types";
import { PII_POLICY_META, ROLE_LABELS } from "../../utils/format";
import { StatusBadge } from "../../components/common/StatusBadge";
import { HeroKnowledgeConstellation } from "../../components/auth/AiKnowledgeGraphCanvas";

interface LocationState {
  newlyRegisteredWorkspace?: WorkspaceSummary;
}

/** Trang chủ nội bộ của không gian làm việc. */
export function WorkspaceHomePage() {
  const { user, orgSettings, departments } = useAuth();
  const location = useLocation();
  const newlyRegistered = (location.state as LocationState | null)?.newlyRegisteredWorkspace;

  const [health, setHealth] = useState<HealthStatus | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [copiedJoinCode, setCopiedJoinCode] = useState(false);

  useEffect(() => {
    let active = true;
    fetchHealth()
      .then((data) => {
        if (active) setHealth(data);
      })
      .catch((err: unknown) => {
        if (active) {
          setHealthError(
            err instanceof Error ? err.message : "Chưa thể kiểm tra kết nối hệ thống."
          );
        }
      });
    return () => {
      active = false;
    };
  }, []);

  if (!user) return null;

  const canAccessAdmin = user.role === "COMPANY_ADMIN" || user.role === "DOC_OWNER";

  async function handleCopyJoinCode(code: string) {
    try {
      await navigator.clipboard.writeText(code);
      setCopiedJoinCode(true);
      setTimeout(() => setCopiedJoinCode(false), 1800);
    } catch {
      // Bỏ qua nếu trình duyệt chặn clipboard
    }
  }

  return (
    <div className="space-y-9 animate-fade-up">
      {/* Banner chúc mừng khi vừa khởi tạo Workspace mới */}
      {newlyRegistered && (
        <div className="animate-pop-in rounded-2xl border border-emerald-200 bg-emerald-50/90 p-5 flex items-start gap-3 shadow-sm">
          <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
          <div className="space-y-1.5 text-sm">
            <div className="font-semibold text-emerald-900">
              Khởi tạo không gian làm việc &ldquo;{newlyRegistered.name}&rdquo; thành công!
            </div>
            <p className="text-emerald-800 leading-relaxed">
              Hệ thống đã tự động kích hoạt gói <strong>Miễn phí (10 GB)</strong>, tạo phòng ban
              mặc định <strong>{newlyRegistered.defaultDepartmentName}</strong> và cấp mã tham gia
              nội bộ{" "}
              <code className="px-1.5 py-0.5 rounded-md bg-white border border-emerald-200 font-mono font-semibold text-emerald-900">
                {newlyRegistered.joinCode}
              </code>
              .
            </p>
          </div>
        </div>
      )}

      {/* Khối Hero chào mừng với nền chuyển sắc đa chiều + Chòm sao Mạng Tri thức AI */}
      <section className="relative overflow-hidden rounded-[24px] border border-white ring-1 ring-ink/[0.06] bg-hero-editorial shadow-[0_18px_48px_-18px_rgba(28,25,23,0.1)]">
        {/* Dải nhấn chuyển sắc thương hiệu Terracotta -> AI Teal */}
        <div
          aria-hidden="true"
          className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
        />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 bg-editorial-dots opacity-45"
        />
        <HeroKnowledgeConstellation />

        <div className="relative p-7 sm:p-9 flex flex-col sm:flex-row sm:items-end justify-between gap-6">
          <div className="space-y-3 max-w-xl">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge variant="brand">{ROLE_LABELS[user.role]}</StatusBadge>
              {orgSettings && (
                <StatusBadge variant="ai">
                  Bảo vệ dữ liệu: {PII_POLICY_META[orgSettings.piiPolicy].shortLabel}
                </StatusBadge>
              )}
            </div>
            <h1 className="text-2xl sm:text-[30px] font-bold tracking-tight text-ink leading-tight">
              Xin chào, {user.fullName}
            </h1>
            <p className="text-sm sm:text-[15px] text-ink-muted leading-relaxed">
              {orgSettings
                ? `Bạn đang làm việc tại không gian tri thức ${orgSettings.orgName}. Mọi phòng ban, thành viên và chính sách bảo mật đều được quản lý tập trung tại đây.`
                : "Chào mừng bạn quay trở lại không gian quản trị PulseWiki.ai."}
            </p>
          </div>

          {canAccessAdmin && (
            <Link
              to="/admin"
              className="btn-editorial-primary group inline-flex items-center gap-2 px-5 py-3 rounded-xl bg-gradient-to-r from-brand via-[#C25439] to-[#B04B32] hover:brightness-105 text-white text-sm font-semibold shadow-lg shadow-brand/25 transition-all duration-200 self-start sm:self-auto shrink-0"
            >
              <span>Mở Quản trị Công ty</span>
              <ArrowRight className="w-4 h-4 group-hover:translate-x-0.5 transition-transform" />
            </Link>
          )}
        </div>
      </section>

      {/* Dải chỉ số tổ chức liền mạch (1 khối thoáng thay cho 3 thẻ tách rời) */}
      {orgSettings && (
        <section className="rounded-2xl bg-white/95 border border-line/80 shadow-[0_10px_32px_-16px_rgba(28,25,23,0.08)] divide-y md:divide-y-0 md:divide-x divide-line/80 grid grid-cols-1 md:grid-cols-3">
          <div className="p-6 space-y-2">
            <div className="flex items-center gap-2 text-xs font-medium text-ink-muted">
              <Building2 className="w-4 h-4 text-brand" />
              <span>Mã tham gia nội bộ</span>
            </div>
            <div className="flex items-center justify-between gap-2 pt-0.5">
              <div className="text-xl font-bold font-mono text-ink tracking-wide">
                {orgSettings.joinCode}
              </div>
              <button
                type="button"
                onClick={() => void handleCopyJoinCode(orgSettings.joinCode)}
                title="Sao chép mã tham gia"
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-line bg-sidebar hover:bg-surface-container text-xs text-ink-muted hover:text-ink transition-colors"
              >
                {copiedJoinCode ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-emerald-600" />
                    <span className="text-emerald-700 font-medium">Đã chép</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5" />
                    <span>Sao chép</span>
                  </>
                )}
              </button>
            </div>
            <p className="text-xs text-ink-muted">
              Tên miền email: {orgSettings.allowedEmailDomain || "Không giới hạn tên miền"}
            </p>
          </div>

          <div className="p-6 space-y-2">
            <div className="flex items-center gap-2 text-xs font-medium text-ink-muted">
              <FolderKanban className="w-4 h-4 text-brand" />
              <span>Phòng ban cố định</span>
            </div>
            <div className="text-2xl font-bold text-ink pt-0.5">
              {departments.length} phòng ban
            </div>
            <p className="text-xs text-ink-muted">
              Bạn đang tham gia {user.departmentIds.length} phòng ban trong tổ chức
            </p>
          </div>

          <div className="p-6 space-y-2">
            <div className="flex items-center gap-2 text-xs font-medium text-ink-muted">
              <ShieldCheck className="w-4 h-4 text-ai" />
              <span>Bảo mật &amp; Chu kỳ rà soát</span>
            </div>
            <div className="text-lg font-bold text-ink pt-0.5">
              {PII_POLICY_META[orgSettings.piiPolicy].shortLabel}
            </div>
            <p className="text-xs text-ink-muted">
              Rà soát định kỳ mỗi {orgSettings.reviewCycleDays} ngày · Độ chặt AI:{" "}
              {Math.round(orgSettings.ragMinRerankScore * 100)}%
            </p>
          </div>
        </section>
      )}

      {/* Lối tắt khu vực Quản trị — thiết kế thoáng, ít viền nặng, nhiều khoảng thở */}
      {canAccessAdmin && (
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-base font-semibold text-ink">Khu vực quản trị công ty</h2>
              <p className="text-xs text-ink-muted mt-0.5">
                Truy cập nhanh các thiết lập tổ chức, phân quyền và tuân thủ dữ liệu.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-x-6 gap-y-4">
            {user.role === "COMPANY_ADMIN" && (
              <>
                <Link
                  to="/admin?tab=departments"
                  className="group p-4 rounded-2xl border border-transparent hover:border-line/90 hover:bg-white/95 hover:shadow-[0_12px_30px_-14px_rgba(28,25,23,0.12)] transition-all duration-200 flex items-start gap-3.5"
                >
                  <span className="w-10 h-10 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0 group-hover:scale-105 transition-transform">
                    <FolderKanban className="w-4 h-4" />
                  </span>
                  <div className="flex-1 min-w-0 space-y-1">
                    <div className="flex items-center justify-between gap-2 font-semibold text-sm text-ink">
                      <span>Phòng ban cố định</span>
                      <ArrowRight className="w-4 h-4 text-ink-muted/60 group-hover:text-brand group-hover:translate-x-0.5 transition-all shrink-0" />
                    </div>
                    <p className="text-xs text-ink-muted leading-relaxed">
                      Tạo mới, chỉnh sửa và sắp xếp không gian tri thức theo từng phòng ban.
                    </p>
                  </div>
                </Link>

                <Link
                  to="/admin?tab=users"
                  className="group p-4 rounded-2xl border border-transparent hover:border-line/90 hover:bg-white/95 hover:shadow-[0_12px_30px_-14px_rgba(28,25,23,0.12)] transition-all duration-200 flex items-start gap-3.5"
                >
                  <span className="w-10 h-10 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0 group-hover:scale-105 transition-transform">
                    <Users className="w-4 h-4" />
                  </span>
                  <div className="flex-1 min-w-0 space-y-1">
                    <div className="flex items-center justify-between gap-2 font-semibold text-sm text-ink">
                      <span>Thành viên &amp; Vai trò</span>
                      <ArrowRight className="w-4 h-4 text-ink-muted/60 group-hover:text-brand group-hover:translate-x-0.5 transition-all shrink-0" />
                    </div>
                    <p className="text-xs text-ink-muted leading-relaxed">
                      Thêm nhân sự, phân quyền theo vai trò và bàn giao tài liệu khi nghỉ việc.
                    </p>
                  </div>
                </Link>
              </>
            )}

            <Link
              to="/admin?tab=pii"
              className="group p-4 rounded-2xl border border-transparent hover:border-line/90 hover:bg-white/95 hover:shadow-[0_12px_30px_-14px_rgba(28,25,23,0.12)] transition-all duration-200 flex items-start gap-3.5"
            >
              <span className="w-10 h-10 rounded-xl bg-ai-soft text-ai flex items-center justify-center shrink-0 group-hover:scale-105 transition-transform">
                <ShieldCheck className="w-4 h-4" />
              </span>
              <div className="flex-1 min-w-0 space-y-1">
                <div className="flex items-center justify-between gap-2 font-semibold text-sm text-ink">
                  <span>Bảo vệ dữ liệu nhạy cảm</span>
                  <ArrowRight className="w-4 h-4 text-ink-muted/60 group-hover:text-ai group-hover:translate-x-0.5 transition-all shrink-0" />
                </div>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Thiết lập chính sách che mờ hoặc chặn PII và kiểm tra thử văn bản trực tiếp.
                </p>
              </div>
            </Link>

            <Link
              to="/admin?tab=audit"
              className="group p-4 rounded-2xl border border-transparent hover:border-line/90 hover:bg-white/95 hover:shadow-[0_12px_30px_-14px_rgba(28,25,23,0.12)] transition-all duration-200 flex items-start gap-3.5"
            >
              <span className="w-10 h-10 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0 group-hover:scale-105 transition-transform">
                <FileClock className="w-4 h-4" />
              </span>
              <div className="flex-1 min-w-0 space-y-1">
                <div className="flex items-center justify-between gap-2 font-semibold text-sm text-ink">
                  <span>Nhật ký Kiểm toán</span>
                  <ArrowRight className="w-4 h-4 text-ink-muted/60 group-hover:text-brand group-hover:translate-x-0.5 transition-all shrink-0" />
                </div>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Tra cứu lịch sử hoạt động bất biến theo hành động, đối tượng và khoảng thời gian.
                </p>
              </div>
            </Link>

            {user.role === "COMPANY_ADMIN" && (
              <Link
                to="/admin?tab=billing"
                className="group p-4 rounded-2xl border border-transparent hover:border-line/90 hover:bg-white/95 hover:shadow-[0_12px_30px_-14px_rgba(28,25,23,0.12)] transition-all duration-200 flex items-start gap-3.5"
              >
                <span className="w-10 h-10 rounded-xl bg-brand-soft text-brand flex items-center justify-center shrink-0 group-hover:scale-105 transition-transform">
                  <CreditCard className="w-4 h-4" />
                </span>
                <div className="flex-1 min-w-0 space-y-1">
                  <div className="flex items-center justify-between gap-2 font-semibold text-sm text-ink">
                    <span>Gói cước &amp; Hạn mức</span>
                    <ArrowRight className="w-4 h-4 text-ink-muted/60 group-hover:text-brand group-hover:translate-x-0.5 transition-all shrink-0" />
                  </div>
                  <p className="text-xs text-ink-muted leading-relaxed">
                    Xem chi tiết dung lượng lưu trữ và so sánh các gói dịch vụ phù hợp quy mô đội ngũ.
                  </p>
                </div>
              </Link>
            )}
          </div>
        </section>
      )}

      {/* Dòng trạng thái hệ thống tinh giản cuối trang (không đóng khung nặng nề) */}
      <footer className="pt-5 border-t border-line/80 flex flex-wrap items-center justify-between gap-3 text-xs text-ink-muted">
        <div className="flex items-center gap-2">
          <Wifi className="w-3.5 h-3.5 text-ai" />
          <span className="font-medium text-ink">Trạng thái dịch vụ</span>
        </div>

        {health ? (
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge variant="success">Hệ thống hoạt động ổn định</StatusBadge>
            <StatusBadge variant="ai">
              Tìm kiếm ngữ nghĩa AI: {health.pgvector ? "Sẵn sàng" : "Đang khởi tạo"}
            </StatusBadge>
          </div>
        ) : healthError ? (
          <span className="text-rose-700">{healthError}</span>
        ) : (
          <span>Đang kiểm tra kết nối...</span>
        )}
      </footer>
    </div>
  );
}
