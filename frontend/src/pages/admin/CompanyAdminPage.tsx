/**
 * Trang Quản trị Công ty gồm 5 Tab có đồng bộ URL query `?tab=...`.
 * Đồng nhất ngôn ngữ thiết kế Fresh Warm Editorial có chiều sâu với phần đầu trang chuyển sắc nhẹ,
 * chòm sao Mạng Tri thức AI và thanh Tab rõ nét, thoáng mắt.
 */

import { useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import {
  CreditCard,
  FileClock,
  FolderKanban,
  ShieldCheck,
  Users,
} from "lucide-react";
import { useAuth } from "../../hooks/useAuth";
import { HeroKnowledgeConstellation } from "../../components/auth/AiKnowledgeGraphCanvas";
import { DepartmentsTab } from "./DepartmentsTab";
import { UsersTab } from "./UsersTab";
import { PiiPolicyTab } from "./PiiPolicyTab";
import { AuditLogsTab } from "./AuditLogsTab";
import { BillingMockTab } from "./BillingMockTab";

type AdminTabKey = "departments" | "users" | "pii" | "audit" | "billing";

interface TabDefinition {
  key: AdminTabKey;
  label: string;
  adminOnly: boolean;
  icon: "departments" | "users" | "pii" | "audit" | "billing";
}

const ALL_TABS: TabDefinition[] = [
  { key: "departments", label: "Phòng ban cố định", adminOnly: true, icon: "departments" },
  { key: "users", label: "Thành viên & Vai trò", adminOnly: true, icon: "users" },
  { key: "pii", label: "Bảo vệ PII & Rà soát", adminOnly: false, icon: "pii" },
  { key: "audit", label: "Nhật ký Kiểm toán", adminOnly: false, icon: "audit" },
  { key: "billing", label: "Gói cước & Hạn mức", adminOnly: true, icon: "billing" },
];

/** Màn hình Quản trị Công ty 5 Tab. */
export function CompanyAdminPage() {
  const { user, orgSettings } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();

  const isCompanyAdmin = user?.role === "COMPANY_ADMIN";

  const visibleTabs = useMemo(
    () => ALL_TABS.filter((tab) => !tab.adminOnly || isCompanyAdmin),
    [isCompanyAdmin]
  );

  const requestedTab = searchParams.get("tab") as AdminTabKey | null;
  const activeTab: AdminTabKey =
    visibleTabs.find((t) => t.key === requestedTab)?.key ??
    (isCompanyAdmin ? "departments" : "audit");

  function selectTab(key: AdminTabKey) {
    setSearchParams({ tab: key }, { replace: true });
  }

  function renderTabIcon(icon: TabDefinition["icon"]) {
    const cls = "w-4 h-4 shrink-0";
    switch (icon) {
      case "departments":
        return <FolderKanban className={cls} />;
      case "users":
        return <Users className={cls} />;
      case "pii":
        return <ShieldCheck className={cls} />;
      case "audit":
        return <FileClock className={cls} />;
      case "billing":
        return <CreditCard className={cls} />;
    }
  }

  return (
    <div className="space-y-7 animate-fade-up">
      {/* Khối tiêu đề trang Quản trị đồng nhất chiều sâu Editorial & đồ họa AI */}
      <section className="relative overflow-hidden rounded-[22px] border border-white ring-1 ring-ink/[0.06] bg-hero-editorial shadow-[0_14px_40px_-18px_rgba(28,25,23,0.09)]">
        <div
          aria-hidden="true"
          className="h-1 w-full bg-gradient-to-r from-brand via-[#D47A5E] to-ai"
        />
        <HeroKnowledgeConstellation />

        <div className="relative px-6 sm:px-8 pt-6 pb-5 space-y-5">
          <div className="space-y-1 max-w-xl">
            <div className="text-xs font-semibold text-brand uppercase tracking-[0.12em]">
              {orgSettings?.orgName ?? "PulseWiki.ai"} · Quản trị &amp; Tuân thủ
            </div>
            <h1 className="text-2xl sm:text-[26px] font-bold tracking-tight text-ink">
              {isCompanyAdmin
                ? "Quản trị Công ty & Bảo mật"
                : "Bảo vệ dữ liệu & Nhật ký Kiểm toán"}
            </h1>
          </div>

          {/* Thanh Tab dạng nổi mềm hài hòa trên nền Editorial */}
          <div className="overflow-x-auto -mx-1 px-1 pb-0.5">
            <div
              className="inline-flex items-center gap-1 p-1 rounded-2xl bg-white/80 backdrop-blur-sm border border-line/80 shadow-sm min-w-max"
              role="tablist"
            >
              {visibleTabs.map((tab) => {
                const isActive = tab.key === activeTab;
                return (
                  <button
                    key={tab.key}
                    type="button"
                    role="tab"
                    aria-selected={isActive}
                    onClick={() => selectTab(tab.key)}
                    className={`inline-flex items-center gap-2 px-3.5 py-2 rounded-xl text-sm font-medium transition-all duration-150 whitespace-nowrap ${
                      isActive
                        ? "bg-gradient-to-r from-brand to-brand-hover text-white shadow-sm shadow-brand/25"
                        : "text-ink-muted hover:text-ink hover:bg-sidebar/80"
                    }`}
                  >
                    {renderTabIcon(tab.icon)}
                    <span>{tab.label}</span>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      </section>

      {/* Nội dung Tab đang chọn */}
      <div>
        {activeTab === "departments" && isCompanyAdmin && <DepartmentsTab />}
        {activeTab === "users" && isCompanyAdmin && <UsersTab />}
        {activeTab === "pii" && <PiiPolicyTab />}
        {activeTab === "audit" && <AuditLogsTab />}
        {activeTab === "billing" && isCompanyAdmin && <BillingMockTab />}
      </div>
    </div>
  );
}
